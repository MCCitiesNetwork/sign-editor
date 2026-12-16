import { once } from 'node:events';
import { expect, poll, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import prismarineChat from 'prismarine-chat';
import { Vec3 } from 'vec3';

/*
 * One small arena: a stone floor high above the world's spawn, one standing sign on it, and the
 * player a block and a half in front of the sign, facing its front. Every spec that touches a
 * sign starts with freshSign(), so no test sees the text another one left.
 *
 * The bots can click and use the sign editor because they end their ticks like a real client
 * (see plugins/bots-1-21-11.ts). They never turn themselves: the server places and turns them
 * (see stand), so the server and the bot cannot disagree about what is in view.
 */

/** The height of the floor: the sign and the player stand one block above it. */
const FLOOR_Y = 200;
/** Where the sign stands. It faces north. */
const SIGN = new Vec3(0, FLOOR_Y + 1, 2);
const SIGN_CENTRE = SIGN.offset(0.5, 0.5, 0.5);
/** In front of the sign, and behind it. */
const FRONT = new Vec3(0.5, FLOOR_Y + 1, 0.5);
const BEHIND = new Vec3(0.5, FLOOR_Y + 1, SIGN.z + 2.5);
/** In front of the sign, further off than the game lets a player edit a sign from. */
const OUT_OF_REACH = new Vec3(0.5, FLOOR_Y + 1, -11.5);
/** How far a standing player's eyes are above their feet. */
const EYE_HEIGHT = 1.62;
/** How long to wait for the server's answer to show, and how often to look. */
const WAIT = { timeout: 8000, interval: 50 };

type Side = 'front' | 'back';
/** Which way a player faces, as the server counts it: degrees, yaw 0 south, pitch -90 straight up. */
type Rotation = { yaw: number; pitch: number };

const UP: Rotation = { yaw: 0, pitch: -90 };

let arenaBuilt = false;
const operators = new WeakSet<PlayerWrapper>();
let ChatMessage: ReturnType<typeof prismarineChat> | undefined;

/** Exactly four lines: the ones given, then blanks. */
function fourLines(lines: string[]): string[] {
  return [0, 1, 2, 3].map(index => lines[index] ?? '');
}

/** The rotation that has a player standing at `feet` look at `target`. */
function towards(feet: Vec3, target: Vec3): Rotation {
  const sight = target.minus(feet.offset(0, EYE_HEIGHT, 0));
  const degrees = 180 / Math.PI;
  return {
    yaw: Math.atan2(-sight.x, sight.z) * degrees,
    pitch: -Math.atan2(sight.y, Math.hypot(sight.x, sight.z)) * degrees,
  };
}

/** The smallest angle between two directions, in degrees. */
function apart(first: number, second: number): number {
  return Math.abs(((first - second) % 360 + 540) % 360 - 180);
}

/**
 * Has the server put the player at `feet` facing `rotation`, and waits until the bot has taken
 * it in. A bot's own look is not used: the server ignores some of them after a teleport.
 */
async function stand(server: ServerWrapper, player: PlayerWrapper, feet: Vec3, rotation: Rotation): Promise<void> {
  // The game's own tp: EssentialsX takes over tp and drops the rotation.
  await server.execute(`minecraft:tp ${player.username} ${feet.x} ${feet.y} ${feet.z} ${rotation.yaw} ${rotation.pitch}`);
  const { entity } = player.bot;
  // The bot counts yaw anticlockwise from north and pitch upwards, both in radians.
  const facing = (): Rotation => ({ yaw: 180 - entity.yaw * 180 / Math.PI, pitch: -entity.pitch * 180 / Math.PI });
  const arrived = () => entity.onGround && entity.position.distanceTo(feet) < 0.01
    && apart(facing().pitch, rotation.pitch) < 0.5
    // Straight up or down, the yaw makes no difference to what is in view.
    && (apart(facing().yaw, rotation.yaw) < 0.5 || Math.abs(rotation.pitch) > 89);
  await poll(() => arrived() || undefined, {
    ...WAIT,
    message: () => `${player.username} was not stood at ${feet} facing ${JSON.stringify(rotation)}; `
      + `at ${entity.position} facing ${JSON.stringify(facing())}`,
  });
}

/** Makes the player an operator, once: every permission of the plugin defaults to operators. */
export async function asOperator(player: PlayerWrapper): Promise<void> {
  if (!operators.has(player)) {
    await player.makeOp();
    operators.add(player);
  }
}

/**
 * Puts a new, unwaxed sign with these front lines in the arena, and stands the player in front
 * of it as an operator, looking at it.
 */
export async function freshSign(server: ServerWrapper, player: PlayerWrapper, ...lines: string[]): Promise<void> {
  if (!arenaBuilt) {
    await server.execute('forceload add -16 -16 16 16');
    await server.execute(`fill -4 ${FLOOR_Y} -4 4 ${FLOOR_Y} 4 minecraft:stone`);
    arenaBuilt = true;
  }
  const messages = fourLines(lines).map(line => JSON.stringify(line)).join(',');
  // Taken away first, so the new sign is a new block and not the old one with other text.
  await removeSign(server);
  await server.execute(`setblock ${SIGN.x} ${SIGN.y} ${SIGN.z} minecraft:oak_sign[rotation=8]{front_text:{messages:[${messages}]}}`);
  await asOperator(player);
  await stand(server, player, FRONT, towards(FRONT, SIGN_CENTRE));
  await expectLines(player, ...lines);
}

/** Stands another player in front of the sign that is already there, as an operator, looking at it. */
export async function joinAtSign(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  await asOperator(player);
  await stand(server, player, FRONT, towards(FRONT, SIGN_CENTRE));
}

/** A fresh sign that says Hello in green on its first line, set by command so it is in the player's history. */
export async function greenHelloSign(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  await freshSign(server, player, 'one');
  player.chat('/sign set 1 &aHello');
  await expectLines(player, 'Hello');
}

/** A fresh sign the player has waxed by command. */
export async function waxedSign(server: ServerWrapper, player: PlayerWrapper, ...lines: string[]): Promise<void> {
  await freshSign(server, player, ...lines);
  player.chat('/sign wax');
  await expect(player).toHaveReceivedMessage('Wax applied.');
}

/** Has the player look away and run a command, which then waits for a right-click. */
export async function commandWaitsForClick(server: ServerWrapper, player: PlayerWrapper, command: string): Promise<void> {
  await lookAway(server, player);
  player.chat(command);
  await expect(player).toHaveReceivedMessage('Right-click a sign to apply this.');
}

/** Moves the player round to the back of the sign, facing it. */
export async function standBehindSign(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  await stand(server, player, BEHIND, towards(BEHIND, SIGN_CENTRE));
}

/** Moves the player out of the sign's reach, still facing it. */
export async function standOutOfReach(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  const below = OUT_OF_REACH.offset(0, -1, 0).floored();
  await server.execute(`setblock ${below.x} ${below.y} ${below.z} minecraft:stone`);
  await stand(server, player, OUT_OF_REACH, towards(OUT_OF_REACH, SIGN_CENTRE));
}

/** Writes the sign's first front line as the game would hold it, from text component data. */
export async function storeFirstLine(server: ServerWrapper, component: string): Promise<void> {
  await server.execute(`data modify block ${SIGN.x} ${SIGN.y} ${SIGN.z} front_text.messages[0] set value ${component}`);
}

/** Takes the sign away. */
export async function removeSign(server: ServerWrapper): Promise<void> {
  await server.execute(`setblock ${SIGN.x} ${SIGN.y} ${SIGN.z} minecraft:air`);
}

/** Faces the sign from where the player stands, so a command acts on it at once. */
export async function lookAtSign(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  const feet = player.bot.entity.position.clone();
  await stand(server, player, feet, towards(feet, SIGN_CENTRE));
}

/** Looks straight up, so a command finds no sign and waits for a right-click. */
async function lookAway(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  await stand(server, player, player.bot.entity.position.clone(), UP);
}

/** Right-clicks the sign, the way a player would. */
export async function rightClickSign(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
  await lookAtSign(server, player);
  await player.bot.activateBlock(player.bot.blockAt(SIGN)!);
}

/** Everything the player's client holds about the sign, or undefined when it sees no sign. */
function signData(player: PlayerWrapper): any {
  const block: any = player.bot.blockAt(SIGN);
  return block?.name === 'oak_sign' ? block.blockEntity : undefined;
}

/** The lines the player sees on one side, as plain text. */
function seenLines(player: PlayerWrapper, side: Side): string[] {
  ChatMessage ??= prismarineChat(player.bot.version);
  const messages: any[] = signData(player)?.[`${side}_text`]?.messages ?? [];
  return messages.map(line => new ChatMessage!(line).toString());
}

async function expectSide(player: PlayerWrapper, side: Side, lines: string[]): Promise<void> {
  await expect.poll(() => seenLines(player, side), WAIT).toEqual(fourLines(lines));
}

/** Waits until the player sees these front lines; lines not given are blank. */
export async function expectLines(player: PlayerWrapper, ...lines: string[]): Promise<void> {
  await expectSide(player, 'front', lines);
}

/** Waits until the player sees these lines on the back of the sign; lines not given are blank. */
export async function expectBackLines(player: PlayerWrapper, ...lines: string[]): Promise<void> {
  await expectSide(player, 'back', lines);
}

/** Waits until what the player's client holds about the sign, colours and all, matches. */
export async function expectData(player: PlayerWrapper, pattern: RegExp): Promise<void> {
  await expect.poll(() => JSON.stringify(signData(player) ?? null), WAIT).toMatch(pattern);
}

/** Waits until the player's client holds the sign as waxed, or as not waxed. */
export async function expectWaxed(player: PlayerWrapper, state: boolean): Promise<void> {
  await expect.poll(() => signData(player)?.is_waxed, WAIT).toBe(state ? 1 : 0);
}

/**
 * Does what should open the sign editor, a command or a click, and waits for the server to
 * open it. Gives the side that was opened.
 */
export async function openEditor(player: PlayerWrapper, trigger: () => unknown): Promise<Side> {
  // Listening starts before the trigger, so an editor that opens at once is not missed.
  const opened = once((player.bot as any)._client, 'open_sign_entity', { signal: AbortSignal.timeout(WAIT.timeout) });
  await trigger();
  const [packet] = await opened.catch(() => {
    throw new Error(`The sign editor did not open for ${player.username}`);
  });
  return packet.isFrontText ? 'front' : 'back';
}

/** Closes the sign editor with these four front lines, as pressing Done does. */
export function submitEditor(player: PlayerWrapper, ...lines: string[]): void {
  player.bot.updateSign(player.bot.blockAt(SIGN)!, fourLines(lines).join('\n'));
}

/** What a console command printed, without its colour codes. */
export async function consoleReply(server: ServerWrapper, command: string): Promise<string> {
  return (await server.execute(command)).replace(/§./g, '');
}

/** mineflayer types tab completions as strings, but on this version each is { match: string }. */
export async function completions(player: PlayerWrapper, text: string): Promise<string[]> {
  const matches = (await player.bot.tabComplete(text)) as unknown[];
  return matches.map(match => (typeof match === 'string' ? match : (match as { match: string }).match));
}

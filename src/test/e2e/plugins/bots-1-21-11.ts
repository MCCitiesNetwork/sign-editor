import { definePlugin } from '@plugwright/runner';

/**
 * Connects every bot as a 1.21.11 client, whatever version the server is, and has it behave
 * enough like one to stay connected.
 *
 * Plugwright hands a bot the server's own version. The bot library is tested up to 1.21.11
 * (and 26.1), and the server here is 26.3, so a bot told to speak 26.3 could not join at all.
 * ViaVersion and ViaBackwards on the server translate for the older client.
 *
 * Done by wrapping the session's bot factory, because plugwright 3.0.0 has no setting for it.
 * `setup` runs after the server is up and before the first bot is made.
 */
const BOT_VERSION = '1.21.11';

/** The packets a client sends in a tick to say where it is or which way it faces. */
const MOVEMENT_PACKETS = new Set(['position', 'position_look', 'look', 'flying']);

export default definePlugin({
    name: 'bots-1-21-11',

    setup({ session }) {
        const createBot = session.createBot.bind(session);

        // Plugwright names a bot pw_ plus four random hex digits. A run makes many bots, so
        // two of them can draw the same name, and a name is a player: a bot that joins under
        // the name of one that is still leaving is refused, or throws the other one out, and a
        // test fails for something it did not do. Each invented name is replaced with one that
        // cannot repeat. A name a test asked for by hand is left alone.
        const run = Date.now().toString(36).slice(-4);
        let made = 0;
        const unique = (name: string) => /^pw_[0-9a-f]{4}$/.test(name) ? `pw_${run}_${(made++).toString(36)}` : name;

        session.createBot = (options) => {
            const bot = createBot({ ...options, username: unique(options.username), version: BOT_VERSION });

            // A real client ends every tick by telling the server so. The bot library does
            // not, and since 26.3 that matters: the server refuses a second position packet
            // until the client has said its tick is over (receivedPositionThisTick, cleared
            // only in handleClientTickEnd). A bot that never says so is kicked by its second
            // position packet, about a second after it joins, with
            // multiplayer.disconnect.invalid_player_movement - which reads like bad
            // coordinates and is not.
            //
            // So every movement packet the bot sends is followed by an end of tick. Done where
            // the packet is written, because the bot sends positions from three places - its
            // movement steps, its answer to a teleport, its answer to a respawn - and a rule
            // tied to any one of them leaves a gap between the other two. Nothing is left
            // running when the bot is gone, either.
            const client: any = (bot as any)._client;
            const write = client.write.bind(client);
            client.write = (name: string, params: unknown) => {
                write(name, params);
                if (MOVEMENT_PACKETS.has(name)) {
                    write('tick_end', {});
                }
            };

            return bot;
        };
    },
});

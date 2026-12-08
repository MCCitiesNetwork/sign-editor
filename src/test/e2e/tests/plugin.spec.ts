import { expect, test } from '@plugwright/runner';
import { asOperator, completions, consoleReply } from './support/signs.js';

test('the plugin enables and /sign version replies', async ({ player }) => {
  await asOperator(player);
  player.chat('/sign version');
  // A digit after the words: the version was put in when the jar was built.
  await expect(player).toHaveReceivedMessage(/SignEditor version \d/);
});

test('the console is told that sign commands need a player', async ({ server }) => {
  await expect(await consoleReply(server, 'sign status')).toContain('Only players can use this command.');
});

test('the console can read the version and the help', async ({ server }) => {
  await expect(await consoleReply(server, 'sign version')).toContain('SignEditor version');
  await expect(await consoleReply(server, 'sign help 2')).toContain('page 2 of 2');
});

test('/sign help pages the commands an operator may use', async ({ player }) => {
  await asOperator(player);
  player.chat('/sign');
  await expect(player).toHaveReceivedMessage('Sign commands (page 1 of 2)');
  await expect(player).toHaveReceivedMessage('/sign [set] <lines> [text] - Set lines');
  await expect(player).not.toHaveReceivedMessage('/sign reload');
  player.chat('/sign help 2');
  await expect(player).toHaveReceivedMessage('Sign commands (page 2 of 2)');
  await expect(player).toHaveReceivedMessage('/sign reload - Reload messages.yml.');
});

test('the aliases run the same command', async ({ player }) => {
  await asOperator(player);
  player.chat('/se version');
  await expect(player).toHaveReceivedMessage('SignEditor version');
  player.chat('/editsign version');
  await expect(player).toHaveReceivedMessage('SignEditor version');
});

test('a player without permissions can run nothing', async ({ player }) => {
  await player.deOp();
  // To a player who may use none of it, the command does not exist.
  player.chat('/sign');
  await expect(player).toHaveReceivedMessage('Unknown or incomplete command');
  const since = player.messageBuffer.length;
  player.chat('/sign version');
  // The game words it differently once the first word has matched.
  await expect(player).toHaveReceivedMessage('Incorrect argument for command', { since });
  await expect(player).not.toHaveReceivedMessage('Sign commands');
  await expect(player).not.toHaveReceivedMessage('SignEditor version');
});

test('an operator is offered every subcommand', async ({ player }) => {
  await asOperator(player);
  const offered = await completions(player, '/sign ');
  for (const subcommand of ['help', 'ui', 'set', 'clear', 'cancel', 'status', 'copy', 'cut', 'paste', 'undo', 'redo',
    'wax', 'unwax', 'version', 'reload']) {
    await expect(offered).toContain(subcommand);
  }
});

test('/sign reload reloads the messages', async ({ player }) => {
  await asOperator(player);
  player.chat('/sign reload');
  await expect(player).toHaveReceivedMessage('Messages reloaded.');
});

test('with nothing done yet, each command says so', async ({ player }) => {
  await asOperator(player);
  player.chat('/sign undo');
  await expect(player).toHaveReceivedMessage('You have nothing to undo.');
  player.chat('/sign redo');
  await expect(player).toHaveReceivedMessage('You have nothing to redo.');
  player.chat('/sign paste');
  await expect(player).toHaveReceivedMessage('Your clipboard is empty.');
  player.chat('/sign cancel');
  await expect(player).toHaveReceivedMessage('You have nothing to cancel.');
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('History: undo available 0, redo available 0');
  await expect(player).toHaveReceivedMessage('Waiting action: none');
  await expect(player).toHaveReceivedMessage('Clipboard: empty');
});

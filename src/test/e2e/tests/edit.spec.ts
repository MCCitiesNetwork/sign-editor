import { expect, test } from '@plugwright/runner';
import { commandWaitsForClick, completions, expectBackLines, expectData, expectLines, expectWaxed, freshSign,
  lookAtSign, removeSign, rightClickSign, standBehindSign, standOutOfReach, storeFirstLine,
  waxedSign } from './support/signs.js';

test('/sign set changes the sign the player is looking at', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two');
  player.chat('/sign set 1 &aHello');
  await expectLines(player, 'Hello', 'two');
  await expectData(player, /green/);
  await expect(player).toHaveReceivedMessage('Before:');
  await expect(player).toHaveReceivedMessage('1: one');
  await expect(player).toHaveReceivedMessage('After:');
  await expect(player).toHaveReceivedMessage('1: Hello');
});

test('/sign set takes a list and a range of lines', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two', 'three', 'four');
  player.chat('/sign set 1,3-4 same');
  await expectLines(player, 'same', 'two', 'same', 'same');
});

test('the short form sets with text and clears without', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two');
  player.chat('/sign 2 second');
  await expectLines(player, 'one', 'second');
  player.chat('/sign 1');
  await expectLines(player, '', 'second');
});

test('/sign clear blanks the lines named, or all of them', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two', 'three');
  player.chat('/sign clear 2');
  await expectLines(player, 'one', '', 'three');
  player.chat('/sign clear');
  await expectLines(player);
});

test('an edit that changes nothing says so', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  player.chat('/sign set 1 one');
  await expect(player).toHaveReceivedMessage('The sign did not change.');
});

test('a bad line number changes nothing', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  player.chat('/sign set 5 nope');
  await expect(player).toHaveReceivedMessage('Line numbers go from 1 to 4, but you typed 5.');
  player.chat('/sign set 3-2 nope');
  await expect(player).toHaveReceivedMessage('The range 3-2 runs backwards.');
  await expectLines(player, 'one');
  await expect(player).not.toHaveReceivedMessage('Before:');
});

test('/sign clear takes line numbers and nothing after them', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  player.chat('/sign clear 1 junk');
  await expect(player).toHaveReceivedMessage("'1 junk' is not a line number.");
  await expectLines(player, 'one');
  await expect(player).not.toHaveReceivedMessage('Before:');
});

test('with no sign in view the action waits for a right-click', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await commandWaitsForClick(server, player, '/sign set 1 clicked');
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('Waiting action: change sign text');
  await rightClickSign(server, player);
  await expectLines(player, 'clicked');
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('Waiting action: none');
});

test('/sign cancel drops the waiting action', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await commandWaitsForClick(server, player, '/sign set 1 never');
  player.chat('/sign cancel');
  await expect(player).toHaveReceivedMessage('Cancelled.');
  await lookAtSign(server, player);
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('Waiting action: none');
  await expectLines(player, 'one');
});

test('/sign undo and redo step through the edits', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  player.chat('/sign set 1 first');
  await expectLines(player, 'first');
  player.chat('/sign set 2 second');
  await expectLines(player, 'first', 'second');
  player.chat('/sign undo');
  await expectLines(player, 'first');
  player.chat('/sign undo');
  await expectLines(player, 'one');
  player.chat('/sign redo');
  await expectLines(player, 'first');
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('History: undo available 1, redo available 1');
});

test('/sign copy and paste carry lines to another sign', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two', 'three');
  player.chat('/sign copy 1-2');
  await expect(player).toHaveReceivedMessage('Lines copied:');
  await expect(player).toHaveReceivedMessage('2: two');
  await expect(player).toHaveReceivedMessage('3: not copied');

  await freshSign(server, player, '', '', 'kept');
  player.chat('/sign paste');
  await expectLines(player, 'one', 'two', 'kept');
});

test('/sign cut copies the lines and blanks them', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two');
  player.chat('/sign cut 1');
  await expect(player).toHaveReceivedMessage('Lines cut:');
  await expectLines(player, '', 'two');
  player.chat('/sign set 2');
  await expectLines(player);
  player.chat('/sign paste');
  await expectLines(player, 'one');
});

test('/sign wax and unwax change the wax on the sign', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  player.chat('/sign wax');
  await expect(player).toHaveReceivedMessage('Wax applied.');
  await expectWaxed(player, true);
  player.chat('/sign unwax');
  await expect(player).toHaveReceivedMessage('Wax removed.');
  await expectWaxed(player, false);
});

test('a player who may bypass wax edits a waxed sign, and the wax stays', async ({ player, server }) => {
  await waxedSign(server, player, 'one');
  player.chat('/sign set 1 through');
  await expectLines(player, 'through');
  await expectWaxed(player, true);
});

test('line arguments complete to selections and to the text already on the sign', async ({ player, server }) => {
  await freshSign(server, player, 'one', 'two');
  await expect(await completions(player, '/sign set ')).toContain('1');
  await expect(await completions(player, '/sign set 2 ')).toContain('two');
});

test('from behind the sign, the back is the side that changes', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await standBehindSign(server, player);
  player.chat('/sign set 1 behind');
  await expectBackLines(player, 'behind');
  await expectLines(player, 'one');
});

test('undoing an edit to a sign that was removed says the sign is gone', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  player.chat('/sign set 1 soon gone');
  await expectLines(player, 'soon gone');
  await removeSign(server);
  player.chat('/sign undo');
  await expect(player).toHaveReceivedMessage('That sign no longer exists.');
});

test('a sign beyond the player\'s reach is not in view, so the action waits for a right-click', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await standOutOfReach(server, player);

  player.chat('/sign set 1 far');
  await expect(player).toHaveReceivedMessage('Right-click a sign to apply this.');
  await expectLines(player, 'one');
});

test('text the sign already has, stored the way the game writes it, counts as no change', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await storeFirstLine(server, '{text:"-=+=-",bold:true}');
  await expectData(player, /bold/);

  player.chat('/sign 1 &l-=+=-');
  await expect(player).toHaveReceivedMessage('The sign did not change.');

  // Two styles: the plugin builds two children of an empty text, this is a parent with a child.
  await storeFirstLine(server, '{text:"a",color:"red",extra:[{text:"b",bold:true}]}');
  await expectData(player, /red/);
  const since = player.messageBuffer.length;
  player.chat('/sign 1 &ca&lb');
  await expect(player).toHaveReceivedMessage('The sign did not change.', { since });
});

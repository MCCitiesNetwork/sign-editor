import { expect, test } from '@plugwright/runner';
import { commandWaitsForClick, expectData, expectLines, expectWaxed, freshSign, greenHelloSign, joinAtSign, openEditor,
  rightClickSign, standOutOfReach, submitEditor, waxedSign } from './support/signs.js';

test('/sign ui opens the editor on the text in its typed form, and Done applies it', async ({ player, server }) => {
  await greenHelloSign(server, player);

  await expect(await openEditor(player, () => player.chat('/sign ui'))).toBe('front');
  // While the editor is open the player is shown the codes, not the colours.
  await expectLines(player, '&aHello');

  submitEditor(player, '&bEdited', 'second');
  await expectLines(player, 'Edited', 'second');
  await expectData(player, /aqua/);
  await expect(player).toHaveReceivedMessage('After:');
});

test('closing the editor without a change puts the real sign back', async ({ player, server }) => {
  await greenHelloSign(server, player);

  await openEditor(player, () => player.chat('/sign ui'));
  await expectLines(player, '&aHello');

  submitEditor(player, '&aHello');
  await expect(player).toHaveReceivedMessage('The sign did not change.');
  await expectLines(player, 'Hello');
  await expectData(player, /green/);
});

test('one trip through the editor is one edit, and untouched lines keep their formatting', async ({ player, server }) => {
  await greenHelloSign(server, player);
  player.chat('/sign set 2 &5&lWheat');
  await expectLines(player, 'Hello', 'Wheat');

  await openEditor(player, () => player.chat('/sign ui'));
  submitEditor(player, '&aHello', '&5&lWheat', 'added');
  await expectLines(player, 'Hello', 'Wheat', 'added');
  await expectData(player, /green.*dark_purple/);

  player.chat('/sign status');
  // The command edits and the editor edit: three, not four.
  await expect(player).toHaveReceivedMessage('History: undo available 3, redo available 0');
});

test('/sign ui waits for a right-click when no sign is in view', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await commandWaitsForClick(server, player, '/sign ui');

  await openEditor(player, () => rightClickSign(server, player));
  submitEditor(player, 'typed');
  await expectLines(player, 'typed');
});

test("the game's own editor takes colour codes and its edit can be undone", async ({ player, server }) => {
  await freshSign(server, player, 'one');

  await openEditor(player, () => rightClickSign(server, player));
  submitEditor(player, '&cRed');
  await expectLines(player, 'Red');
  await expectData(player, /red/);

  player.chat('/sign undo');
  await expectLines(player, 'one');
});

test('/sign ui opens a waxed sign for a player who may bypass wax, and the wax comes back', async ({ player, server }) => {
  await waxedSign(server, player, 'one');

  await openEditor(player, () => player.chat('/sign ui'));
  submitEditor(player, 'rewritten');
  await expectLines(player, 'rewritten');
  await expectWaxed(player, true);
});

test('walking out of reach ends the editor session, and what is submitted after is dropped', async ({ player, server }) => {
  await waxedSign(server, player, 'one');
  await openEditor(player, () => player.chat('/sign ui'));
  await expectWaxed(player, false);

  await standOutOfReach(server, player);
  await expect(player).toHaveReceivedMessage('Your sign editor session ended.');
  await expectWaxed(player, true);
  await expectLines(player, 'one');

  submitEditor(player, 'too late');
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('History: undo available 0, redo available 0');
  await expectLines(player, 'one');
});

test('/sign cancel ends the editor session, and what is submitted after is dropped', async ({ player, server }) => {
  await freshSign(server, player, 'one');
  await openEditor(player, () => player.chat('/sign ui'));

  player.chat('/sign cancel');
  await expect(player).toHaveReceivedMessage('Cancelled.');

  submitEditor(player, '&cliteral');
  player.chat('/sign status');
  await expect(player).toHaveReceivedMessage('History: undo available 0, redo available 0');
  await expectLines(player, 'one');
});

test('a sign one player has open is in use for another, and still counts as waxed', async ({ player, server, createPlayer }) => {
  await waxedSign(server, player, 'one');
  await openEditor(player, () => player.chat('/sign ui'));
  await expectWaxed(player, false);

  const other = await createPlayer();
  await joinAtSign(server, other);
  other.chat('/sign ui');
  await expect(other).toHaveReceivedMessage('Another player is editing that sign.');
  other.chat('/sign wax');
  await expect(other).toHaveReceivedMessage('The sign did not change.');

  submitEditor(player, 'mine');
  await expectLines(player, 'mine');
  await expectWaxed(player, true);
});

#!/usr/bin/env python3
"""Regression guards for the review items whose failure branch cannot be created
from the UI on a release build: a locked page, a failed rename, a pack that
carries media, the content markers, and a cancelled install.

These are source guards, not device proofs. Each one fails by review number, so a
red run says which item was undone without opening the log. The device proof for
#3 lives in tools/pin_upgrade_test.sh, and #1 is proven by arithmetic in
tools/test/HijriArithmeticTest.java.

Usage: python3 tools/check_fixes.py <repo root>
"""
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else '.'
SRC = os.path.join(ROOT, 'app', 'src', 'main', 'java', 'com', 'fathyoman', 'awrad')

FAILED = []


def read(name):
    path = os.path.join(SRC, name)
    with open(path, encoding='utf-8') as f:
        return f.read()


def check(item, ok, message):
    if ok:
        print('ok   #%s %s' % (item, message))
    else:
        print('FAIL #%s %s' % (item, message))
        FAILED.append(item)


def main():
    pin = read('Pin.java')
    padmin = read('PageAdminActivity.java')
    data = read('Data.java')
    channel = read('ContentChannel.java')
    page = read('PageActivity.java')
    player = read('Player.java')
    admin = read('AdminActivity.java')
    update = read('Update.java')
    svc = read('PrayerAlertService.java')
    sheet = read('AdhanSheet.java')
    rem = read('Reminders.java')

    # #3 - a saved PIN is never deleted, and the default opens only when none is stored
    check('3', 'remove(KEY)' not in pin,
          'Pin.java never removes a stored PIN')
    check('3', 'DEFAULT_PASSWORD' in pin and pin.count('DEFAULT_PASSWORD') == 1,
          'the shipped default is used in one place only (check), never written')

    # #4 - the page admin save consults Data.setText and keeps a draft on failure
    check('4', 'if (Data.setText(pageId, i, t))' in padmin,
          'the save handler reads the value Data.setText returns')
    check('4', 'Data.isPageLocked(pageId)' in padmin,
          'a locked page is reported as locked, not as saved')
    check('4', 'Extras.saveDraft(pageId, i, t)' in padmin,
          'a failed write is kept as a draft')

    # #5 - nothing deletes the working content before the new copy is in place
    check('5', 'deleteRec(cur)' not in data,
          'Data.java does not delete files/content before a rename')
    check('5', 'fos.getFD().sync()' in data,
          'each packed file is flushed and fsynced before the swap')

    # #6 - a pack's pictures and audio are reachable
    check('6', 'Data.assetOpen(this, path)' in page,
          'the page reads pictures through Data.assetOpen (content first)')
    check('6', 'Data.contentFile(fp)' in player,
          'the player looks for packed audio in files/content')

    # #7 - files/content has one writer, and it writes the markers
    check('7', 'swapInContent' not in data,
          'Data.java keeps no second rotation of files/content')
    check('7', 'static String installSnapshot(' in channel,
          'ContentChannel.installSnapshot is the one rotation')
    check('7', data.count('ContentChannel.installSnapshot(') >= 2,
          'both pack paths go through it')
    check('7', '"ok"' in channel and '"version"' in channel,
          'the markers the channel reads are written into the new copy')

    # #9 - "offered" is not read as "installed"
    check('9', 'Update.archiveVersionCode(' in admin,
          'the downloaded APK versionCode is read before installing')
    check('9', 'offeredVersionCode' in update,
          'apkNewer compares the offered versionCode with the installed one')
    i_seen = admin.find('Update.setSeenRun')
    i_arch = admin.find('Update.archiveVersionCode(')
    check('9', i_arch != -1 and i_seen > i_arch,
          'seenRun is written after the version check, never as proof of an install')

    # P1 - the alert ends when the sound ends, not on a fixed timer
    check('P1', '25000L' not in svc and '6 * 60000L' not in svc,
          'no fixed 4s/25s/6min close timer is left in the alert service')
    check('P1', 'CEILING_MS' in svc and 'h.postDelayed(finishNow, CEILING_MS)' in svc,
          'one long ceiling timer is the only time-based close')
    check('P1', 'stopSelf(lastStartId)' in svc and 'stopSelf();' not in svc,
          'the service stops the start it owns, not whichever start is current')
    check('P1', 'releaseAudio();\n        h.removeCallbacksAndMessages(null);\n        done = false;' in svc,
          'a new alert releases the old sound on purpose before it starts')

    # P4 - the last words of a spoken alert are not cut off
    check('P4', 'TTS_TAIL_MS' in svc and 'h.postDelayed(finishNow, TTS_TAIL_MS)' in svc,
          'a spoken alert waits out the engine tail before it stops')

    # P5 - the prayer channels can sound in Do Not Disturb and pick up new sounds
    check('P5', 'awrad-pr-tone-v2' in svc and 'deleteNotificationChannel' in svc,
          'new channel ids, and the old channels are deleted once')
    check('P5', svc.count('setBypassDnd(true)') >= 3,
          'all three prayer channels bypass Do Not Disturb')

    # P6 - two alerts never share a notification id
    check('P6', 'return pre ? 4400 + k : 4410 + k;' in svc,
          'a pre alert and a time alert carry different ids')

    # P7 - a broken adhan download is shown as broken, not silently swapped for a tone
    check('P7', 'static String state(Context c, String id)' in sheet and '"short"' in sheet,
          'the adhan sheet tells a missing file from a truncated one')
    check('P7', 'الملف ناقص' in sheet,
          'the row says the file is incomplete instead of just "not downloaded"')

    # R1 - occasion reminders arrive the day before, at 09:00, and say "tomorrow"
    check('R1', 'o.optBoolean("dayBefore", false)' in rem and 'Hijri.of(t.get(' in rem,
          'the Hijri filter is read on tomorrow\'s date for a day-before entry')
    check('R1', 'null, "white", true' in rem and 'null, "1:9", true' in rem and 'null, "12:9", true' in rem,
          'white days, ashura and arafah are seeded as day-before entries')
    check('R1', 'smartDayBeforeMade' in rem,
          'a phone that already seeded the old set is migrated once')

    if FAILED:
        print('\n%d guard(s) failed: %s' % (len(FAILED), ', '.join('#' + i for i in FAILED)))
        return 1
    print('\nall source guards hold')
    return 0


if __name__ == '__main__':
    sys.exit(main())

package io.github.ratlizard.deerlizard;

import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import co.harrishill.board.touch.detection.RawDataGlyphDetector;
import co.harrishill.board.touch.tracking.BoardContactEvent;
import co.harrishill.board.touch.tracking.TrackerParameters;

/**
 * Two of the Chop Chop pieces as Cythera's controls, each a joystick: the
 * spice mill walks and passes a turn, and the little chef carries out a
 * command on the square next to the hero. Glyph 0 is a finger and 1 up a
 * piece (the Godot SDK's README: "glyph_id 0 == finger; 1+ == a piece"), so
 * the Chop Chop pieces are the Unity SDK's simulator icon numbers plus one:
 * spoon 1, sponge 2, spice mill 3, knife 4, little chef 5. Read on the Board
 * on 25 October 2026: with the icon numbers taken as they stand, the sponge
 * was the joystick, the mill attacked, the knife talked and the chef did
 * nothing. The spoon, sponge and knife do nothing.
 *
 * Both joysticks work alike (Stick). Where a piece is set down is its
 * centre, and Rings draws a ring of eight segments around it, far enough out
 * to be seen past the piece's base. Pushed until the piece's edge reaches
 * the ring (enter), the piece points in the direction of the octant its
 * centre is in; moved into another octant it points that way instead;
 * brought back inside leave, or lifted, it points nowhere. Turned in place
 * while it points nowhere, it counts the turn, and where it stands after the
 * turn is its centre (TURN_STEP).
 *
 *   The mill holds down the keypad key of its direction (8 up, 9 up and
 *   right, 6 right, and on round to 7); the game walks on while the key is
 *   held (cythera_keys.md: a GetKeys loop). Turned, it presses keypad 5 once
 *   for each TURN degrees, which passes a turn; Rings fills an arc as the
 *   turn builds and flashes the ring when it passes. Until 28 October 2026
 *   it walked from 40 pixels out, well inside the ring, and the maintainer
 *   found it too ready to walk.
 *
 *   The chef is turned to choose one of COMMANDS: set down it reads None,
 *   and each STEP degrees clockwise is the next, round in a circle. Pushed
 *   into a direction, it presses the command's letter and then that
 *   direction's keypad key, once for each push out from the middle: the
 *   letter arms the command and the key carries it out on the square that
 *   way (cythera_keys.md, "How the letter and the arrow relate"), and the
 *   game goes back to its usual mode after each one, so each push is armed
 *   afresh. At None a push does nothing. While it reads a command a
 *   finger's tap on the game is also that command's letter and then the
 *   press (MainActivity), which carries the command out on what is tapped
 *   (TDroppableWindow::MouseRoutine); at None, or with the chef lifted, a
 *   tap is a plain click.
 *
 * The detector's orientation is degrees anticlockwise from vertical
 * (e-z-g-disassembly, notes/carmen-time.md); only the change since set-down
 * is used.
 *
 * A finger is the game's mouse, unchanged (MainActivity). On the map, in
 * MOVE mode, the game reads a press by its gesture (MouseRoutine, 68K
 * CODE5+006484): a quick click Looks, and Searches as well when the square is
 * within reach; a double click does what suits what is there (walks to an
 * empty square, talks to a person or attacks a hostile one, uses an item,
 * Looks otherwise); a press held still for twice the double-click time opens
 * the Commands menu; a press on the hero that moves walks the hero towards
 * the finger while it is held; a press on a reachable item that moves
 * slides, drops or throws it. An armed command or a script asking for a
 * target takes the click first, and off the map a click is a click.
 */
final class PieceStick implements RawDataGlyphDetector.ContactEventWriter {
    static final String TAG = MainActivity.TAG;
    static final String MODEL = "chop_chop_v1.4.0.tflite";
    static final int MILL = 3, CHEF = 5;
    /** A piece's base, in display pixels from its centre, when the detector's box gives nothing sensible. */
    static final float BASE = 110;
    /** The push before a piece points, in display pixels, whatever its base: at least, and at most. */
    static final float PUSH_MIN = 90, PUSH_MAX = 170;
    /** Display pixels back from enter at which a piece stops pointing. */
    static final float RETURN = 24;
    /** Degrees past an octant's edge before the direction changes. */
    static final double SLACK = 8;
    /** Degrees the mill is turned in place for each keypad 5. */
    static final double TURN = 60;
    /** Degrees the chef is turned for each step of the dial, and past a step's edge before it changes. */
    static final double STEP = 60, CHEF_SLACK = 8;
    /** Ms a contact must stay one glyph before it acts. */
    static final long STEADY = 250;
    /** A touch that starts within NEAR display pixels of where a piece was seen in the last RECENT ms is a piece's, not a finger's. */
    static final float NEAR = 160;
    static final long RECENT = 400;
    /** Ms a contact must have been a piece before it marks one. */
    static final long REAL = 80;
    /**
     * How a turn is told from a push. A piece's detected centre moves as it
     * is turned, since no piece is round, and the chef turned in place
     * pressed a command now and then (the maintainer, 12 November 2026).
     * From 18 November a piece took no push within SETTLE ms of turning more
     * than 1.5 degrees between two events. The detector's orientation
     * wavers by more than that on a piece held still, so a push went through
     * only once the piece had been held quite still at the ring, and a
     * centre that drifted while the chef was turned was still a push as soon
     * as the turn ended: the chef carried out a command as it was chosen
     * (the maintainer, 18 December 2026).
     *
     * Now the orientation is compared with the one at the last turn step,
     * and a turn step is TURN_STEP degrees from it. A step whose centre has
     * moved less than DRIFT display pixels is a turn: it counts on the dial
     * or the mill's arc, and while the piece points nowhere, the place it
     * has moved to is its centre from then on, so drift from turning is
     * never a push. A step whose centre has moved further is a push that
     * turned the piece a little, and counts for nothing. For SETTLE ms after
     * a turn or a set-down the centre follows the piece, as it is let go of.
     */
    static final double TURN_STEP = 10;
    static final float DRIFT = 60;
    static final long SETTLE = 250;
    /** Ms after the chef's last turn before the dial is set back to the middle of its command. */
    static final long RECENTRE = 400;
    /**
     * Ms a piece that is down may go unseen before it counts as lifted. A
     * piece is down until its contact ends, and a contact the detector drops
     * without an end left the piece down for good: a held keypad key stayed
     * held, the other piece stayed blocked, and the piece, set down again
     * under a new contact, was ignored because the old one was still its
     * contact (the maintainer, 18 December 2026: the pieces' state froze).
     * The detector reports every contact in every frame, a piece at rest as
     * stationary (the Godot SDK's README, 60 frames a second), so a piece
     * unseen for LOST ms has gone. Once it counts as lifted, the same piece
     * under a new contact is set down afresh.
     *
     * A piece lifted while it pointed also kept its direction, and "one
     * piece at a time" then blocked the other piece until the first was set
     * down again. Lifted, a piece now points nowhere (Stick.lift).
     */
    static final long LOST = 300;
    /** Ms between checks for a piece gone unseen. */
    static final long WATCH = 100;

    /** The Mac key code and character of each octant's keypad key, clockwise from up. */
    static final int[][] KEYS = {
        { 0x5B, '8' }, { 0x5C, '9' }, { 0x58, '6' }, { 0x55, '3' },
        { 0x54, '2' }, { 0x53, '1' }, { 0x56, '4' }, { 0x59, '7' } };
    static final int[] KEYPAD_5 = { 0x57, '5' };
    /** The chef's dial, clockwise from where it is set down: a name, and the Mac key code and character of its letter (cythera_keys.md, "Command modes"). */
    static final String[] COMMANDS = { "None", "Look", "Talk", "Attack", "Use", "Take" };
    static final int[][] LETTERS = { null, { 0x25, 'l' }, { 0x11, 't' }, { 0x00, 'a' }, { 0x20, 'u' }, { 0x05, 'g' } };

    /** One piece as a joystick: where it was set down, where it is, which way it points. */
    static final class Stick {
        int contact = -1;            // the contact, or -1 while the piece is not down
        int glyph;                   // the piece, for the log
        float cx, cy, x, y;          // its centre, and where it is now
        float enter, leave;          // display pixels from the centre to point, and to stop
        double facing, turned;       // its orientation at the last turn step, and the turn counted
        float stepX, stepY;          // where it was at the last turn step
        long turnedAt;               // when it last turned a step, or was set down
        long seenAt;                 // when its contact was last in the detector's events
        int octant = -1;             // the direction it points, or -1
        boolean blocked;             // pushed while the other piece pointed: does nothing until brought back

        boolean down() { return contact >= 0; }

        /** Lifted, or gone unseen: down no more, and pointing nowhere. */
        void lift() { contact = -1; octant = -1; blocked = false; }

        /** Set down at C: its base is half the larger side of the detector's box, if that is sensible. */
        void setDown(BoardContactEvent c) {
            contact = c.contactId; glyph = c.glyphId; cx = x = stepX = c.positionX; cy = y = stepY = c.positionY;
            facing = c.orientation; turned = 0; octant = -1; blocked = false;
            turnedAt = seenAt = SystemClock.uptimeMillis();
            float box = Math.max(c.boundingBoxExtentsX, c.boundingBoxExtentsY);
            float base = box > 160 ? box / 2 : box;   // the box's whole side or half of it; which is not documented
            if (base < 40 || base > 200) base = BASE;
            enter = Math.max(PUSH_MIN, Math.min(PUSH_MAX, Rings.RADIUS - Rings.WIDTH / 2 - base));
            leave = enter - RETURN;
            Events.note(String.format("[piece] glyph %d down at %.0f,%.0f, box %.0f x %.0f, base %.0f, points from %.0f out",
                c.glyphId, cx, cy, c.boundingBoxExtentsX, c.boundingBoxExtentsY, base, enter));
        }

        /** Moved to C: the octant it points in now, or -1; a turn step made while it points nowhere is added to turned. */
        int moved(BoardContactEvent c) {
            x = c.positionX; y = c.positionY;
            long now = SystemClock.uptimeMillis();
            seenAt = now;
            double step = turn(facing, c.orientation);
            boolean turnStep = false;
            if (Math.abs(step) >= TURN_STEP) {
                turnStep = Math.hypot(x - stepX, y - stepY) < DRIFT;
                if (turnStep) turnedAt = now;
                facing = c.orientation; stepX = x; stepY = y;
            }
            // Just turned or set down, and pointing nowhere: where it is now is its centre.
            boolean settling = octant < 0 && now - turnedAt < SETTLE;
            if (settling) { cx = x; cy = y; }
            float dx = x - cx, dy = y - cy;
            double r = Math.hypot(dx, dy);
            if (settling || r < (octant < 0 ? enter : leave)) {
                if (turnStep) turned += step;
                if (octant >= 0) Events.note(String.format("[piece] glyph %d back in, %.0f out", glyph, r));
                return octant = -1;
            }
            double deg = (Math.toDegrees(Math.atan2(dx, -dy)) + 360) % 360;  // clockwise from up; the screen's Y runs down
            int o = (int) Math.round(deg / 45) % 8;
            if (octant >= 0 && o != octant && Math.abs(turn(octant * 45, deg)) < 22.5 + SLACK) o = octant;
            if (o != octant) Events.note(String.format("[piece] glyph %d points %s, %.0f out", glyph, WAYS[o], r));
            return octant = o;
        }
    }

    static final String[] WAYS = { "up", "up right", "right", "down right", "down", "down left", "left", "up left" };

    static volatile PieceStick current;

    final MainActivity activity;
    final java.util.Map<Integer, long[]> since = new java.util.HashMap<>();   // contact: glyph, first time
    final java.util.Map<Integer, long[]> born = new java.util.HashMap<>();    // the same, for marking
    final float[][] marks = new float[16][];                                  // x, y, time of recent piece contacts
    int markAt;
    final java.util.BitSet seen = new java.util.BitSet();
    final Stick mill = new Stick(), chef = new Stick();
    int held = -1;                // the mill's keypad key held down, as an octant, or -1
    long passedAt;                // when the mill last passed a turn, for Rings
    volatile int command;         // the chef's reading, an index into COMMANDS
    long actedAt;                 // when the chef last carried out a command, for Rings

    PieceStick(MainActivity a) { activity = a; }

    /** Loads the model and starts listening; false if the SDK would not. */
    static boolean start(MainActivity a) {
        try {
            File model = new File(new File(a.getFilesDir(), "board_models"), MODEL);
            if (!model.exists()) {
                model.getParentFile().mkdirs();
                try (InputStream in = a.getAssets().open(MODEL); OutputStream o = new FileOutputStream(model)) {
                    byte[] buf = new byte[1 << 16];
                    for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                }
            }
            if (!RawDataGlyphDetector.loadModelFromFile(model.getPath())) { Log.w(TAG, "[piece] the Chop Chop model did not load"); return false; }
            // The SDK's defaults (board_input.gd): smoothing, persistence, fast tracking.
            if (!RawDataGlyphDetector.activate(new TrackerParameters(0.035f, 0.004f, 4, true))) { Log.w(TAG, "[piece] the detector did not activate"); return false; }
            current = new PieceStick(a);
            RawDataGlyphDetector.addContactEventWriter(current);
            final PieceStick p = current;
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.postDelayed(new Runnable() {
                @Override public void run() { p.expire(); h.postDelayed(this, WATCH); }
            }, WATCH);
            Log.i(TAG, "[piece] the Chop Chop pieces are the controls");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "[piece] " + t);
            return false;
        }
    }

    /** The letter a finger's tap is to press first, or null for a plain click. */
    static int[] letter() {
        PieceStick p = current;
        return p == null || !p.chef.down() ? null : LETTERS[p.command];
    }

    boolean steady(BoardContactEvent c) {
        long now = System.currentTimeMillis();
        long[] s = since.get(c.contactId);
        if (s == null || s[0] != c.glyphId) { since.put(c.contactId, new long[] { c.glyphId, now }); return false; }
        return now - s[1] >= STEADY;
    }

    synchronized void mark(float x, float y) { marks[markAt++ % marks.length] = new float[] { x, y, System.currentTimeMillis() }; }

    /** Whether a touch at X, Y (display pixels) is a piece's rather than a finger's: a piece on the screen also touches it. */
    static boolean nearPiece(float x, float y) {
        PieceStick p = current;
        if (p == null) return false;
        synchronized (p) {
            long now = System.currentTimeMillis();
            for (float[] m : p.marks)
                if (m != null && now - (long) m[2] < RECENT && Math.hypot(m[0] - x, m[1] - y) < NEAR) return true;
        }
        return false;
    }

    static boolean gone(BoardContactEvent c) {
        return c.phaseId == BoardContactEvent.BC_PHASE_ENDED || c.phaseId == BoardContactEvent.BC_PHASE_CANCELED;
    }

    /** Degrees from A to B, in -180 to 180. */
    static double turn(double a, double b) { return ((b - a) % 360 + 540) % 360 - 180; }

    void press(int[] key) {
        Emulator emu = activity.emulator;
        emu.post(() -> Native.keyDown(key[0], key[1]));
        SystemClock.sleep(60);
        emu.post(() -> Native.keyUp(key[0], key[1]));
    }

    @Override
    public void onContactEvents(List<BoardContactEvent> contacts, long a, long b) {
        BoardContactEvent m = null, d = null;
        for (BoardContactEvent c : contacts) {
            if (c.phaseId == BoardContactEvent.BC_PHASE_BEGAN || gone(c))
                Events.note(String.format("[contact] %d %s: type %d glyph %d at %.0f,%.0f facing %.0f",
                    c.contactId, gone(c) ? "off" : "on", c.typeId, c.glyphId, c.positionX, c.positionY, c.orientation));
            if (c.typeId != BoardContactEvent.BC_TYPE_GLYPH || c.glyphId <= 0) { born.remove(c.contactId); continue; }   // 0 is a finger
            // A fingertip is read as a piece now and then, for 30 to 45 ms
            // (the knife and the spoon on 28 October 2026). Marked at once,
            // each of those flickers threw away every tap near it for RECENT
            // ms, and taps in a row kept throwing each other away. So a
            // contact marks a piece only once it has been one for REAL ms.
            if (gone(c)) born.remove(c.contactId);
            else {
                long now = System.currentTimeMillis();
                long[] first = born.get(c.contactId);
                if (first == null || first[0] != c.glyphId) born.put(c.contactId, first = new long[] { c.glyphId, now });
                if (now - first[1] >= REAL) mark(c.positionX, c.positionY);
            }
            boolean held = c.contactId == mill.contact || c.contactId == chef.contact;
            if (gone(c)) { since.remove(c.contactId); if (!held) continue; }
            // A contact acts only once it has been the same glyph for STEADY ms: a landing piece
            // flickered between glyphs in the SheepShaver app's runs (22 October 2026).
            else if (!held && !steady(c)) continue;
            if (!seen.get(c.glyphId)) {
                seen.set(c.glyphId);
                Events.note("[piece] first seen: glyph " + c.glyphId + (c.glyphId == MILL ? " (the joystick)"
                    : c.glyphId == CHEF ? " (the command joystick)" : " (ignored)"));
            }
            if (c.glyphId == MILL && m == null && (!mill.down() || c.contactId == mill.contact)) m = c;
            if (c.glyphId == CHEF && d == null && (!chef.down() || c.contactId == chef.contact)) d = c;
        }
        if (m == null && d == null) return;
        try {
            if (m != null) millMoved(m);
            if (d != null) chefMoved(d);
        } finally { activity.rings.postInvalidate(); }
    }

    synchronized void millMoved(BoardContactEvent c) {
        if (!mill.down()) { if (!gone(c)) mill.setDown(c); return; }
        if (gone(c)) { release(); mill.lift(); Events.note("[piece] mill lifted"); return; }
        int o = mill.moved(c);
        // One piece at a time: pushed while the chef points, the mill does
        // nothing until it is brought back inside its ring.
        if (o < 0) mill.blocked = false;
        else if (!mill.blocked && chef.octant >= 0 && !chef.blocked) { mill.blocked = true; Events.note("[piece] mill blocked: the chef points"); }
        if (mill.blocked) o = -1;
        if (Math.abs(mill.turned) >= TURN) {
            mill.turned -= Math.signum(mill.turned) * TURN;
            passedAt = SystemClock.uptimeMillis();
            Events.note("[piece] mill turned: keypad 5");
            new Thread(() -> press(KEYPAD_5), "piece-turn").start();
        }
        if (o == held) return;
        release();
        if (o < 0) return;
        held = o;
        final int[] key = KEYS[o];
        activity.emulator.post(() -> Native.keyDown(key[0], key[1]));
    }

    /** A piece down and unseen for LOST ms is lifted, and the mill's key let go (LOST). */
    synchronized void expire() {
        long now = SystemClock.uptimeMillis();
        boolean changed = false;
        if (mill.down() && now - mill.seenAt > LOST) {
            release(); mill.lift(); changed = true;
            Events.note("[piece] mill unseen for " + LOST + " ms: lifted");
        }
        if (chef.down() && now - chef.seenAt > LOST) {
            chef.lift(); changed = true;
            Events.note("[piece] chef unseen for " + LOST + " ms: lifted, " + COMMANDS[command] + " kept");
        }
        if (changed) activity.rings.postInvalidate();
    }

    void release() {
        if (held < 0) return;
        final int[] key = KEYS[held];
        activity.emulator.post(() -> Native.keyUp(key[0], key[1]));
        held = -1;
    }

    synchronized void chefMoved(BoardContactEvent c) {
        if (!chef.down()) {
            if (gone(c)) return;
            // Set down again, it reads the command it read when lifted, at
            // the middle of that command's step.
            chef.setDown(c); chef.turned = -command * STEP;
            return;
        }
        if (gone(c)) { chef.lift(); Events.note("[piece] chef lifted: plain clicks, " + COMMANDS[command] + " kept"); return; }
        int was = chef.octant;
        int o = chef.moved(c);
        // One piece at a time: pushed while the mill walks, the chef does
        // nothing until it is brought back inside its ring.
        if (o < 0) chef.blocked = false;
        else if (!chef.blocked && (held >= 0 || (mill.octant >= 0 && !mill.blocked))) { chef.blocked = true; Events.note("[piece] chef blocked: the mill points"); }
        // The dial: clockwise is the orientation falling, and only the turn
        // made in place counts (Stick.moved), so pushing does not change the command.
        double cw = -chef.turned;
        int n = COMMANDS.length;
        int pick = ((int) Math.round(cw / STEP) % n + n) % n;
        if (pick != command && Math.abs(turn(command * STEP, cw)) >= STEP / 2 + CHEF_SLACK) {
            command = pick;
            Events.note("[piece] chef turned: " + COMMANDS[pick]);
        }
        // Once it stops turning, the dial goes back to the middle of its
        // command, so that a small turn after that does not change it.
        if (chef.turnedAt != 0 && SystemClock.uptimeMillis() - chef.turnedAt > RECENTRE)
            chef.turned = -(cw - turn(command * STEP, cw));
        // Once for each push out from the middle: moved round the ring into
        // another direction, it carried out the command again for each one it
        // passed, which read as too ready to act (the maintainer, 18
        // December 2026).
        if (chef.blocked || o < 0 || was >= 0) return;
        final int[] letter = LETTERS[command], key = KEYS[o];
        if (letter == null) return;
        actedAt = SystemClock.uptimeMillis();
        Events.note("[piece] chef pushed: " + (char) letter[1] + " and keypad " + (char) key[1]);
        new Thread(() -> { press(letter); SystemClock.sleep(120); press(key); }, "piece-command").start();
    }
}

package io.github.ratlizard.deerlizard;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * What PieceStick's two joysticks are doing, drawn on top of the game in
 * display pixels.
 *
 * Around each piece: a ring of eight segments for the eight directions, far
 * enough out to be seen past the piece's base (on 28 October 2026, at 150
 * pixels, the maintainer found it barely wider than the mill), with the
 * whole slice from the centre out to the ring filled in the direction the
 * piece points; a small circle at the centre, inside which turning counts;
 * and a line from the centre to where the piece is now.
 *
 * The mill fills an arc as a turn builds, ARC pixels out and ARC_WIDTH wide,
 * so that it shows past the mill's base: at 40 pixels out it was under the
 * base (the maintainer, 12 November 2026). When a turn passes, the whole
 * ring flashes for FLASH ms.
 *
 * While one piece points, the other can do nothing (PieceStick) and is drawn
 * in gray at half strength.
 *
 * Above the chef's ring is the one command the dial reads, drawn as one of
 * the program's cursors (CURSORS; cursors.py writes them at build time) with
 * its name under it. When the dial moves on, the old command slides to one
 * side and fades while the new one slides in from the other, over FADE ms.
 * The maintainer asked on 12 November 2026 for one icon as a carousel in
 * place of all six round the ring. The slice it is pushed into flashes
 * when the command is carried out. A command armed from the keyboard shows
 * one targeting cursor, 136, for every verb (TDroppableWindow::CursorRoutine,
 * the workbench's doc/functions). These are the cursors the program sets when
 * the command runs from a click or the command menu
 * (TDroppableWindow::MouseRoutine), 128 plus ChangeCursor's number: 170 the
 * plain arrow (42), 141 Look (13), 160 Talk (32), 162 Attack (34), 165 Use
 * (37). Take sets none, so it has 140 (12), the cursor of an item being
 * dragged. Use has 151, the hand with a raised finger, in place of 165's
 * green cross (the maintainer's choice, 18 November 2026). Without the pictures, the names are written instead.
 *
 * Nothing is drawn for a piece that is not down. The view takes no touches;
 * MainActivity's view below it does.
 */
final class Rings extends View {
    static final float RADIUS = 230, WIDTH = 40, INNER = 40;
    static final long FLASH = 450, FADE = 260;
    /** The mill's turn arc: display pixels from the centre to its middle, and its width. */
    static final float ARC = 160, ARC_WIDTH = 80;
    /** The program's cursor ('crsr') for each of PieceStick.COMMANDS. build.sh reads this line. */
    static final int[] CURSORS = {170, 141, 160, 162, 151, 140};
    /** Display pixels a cursor's 16 is drawn at. */
    static final int ICON = 64;
    final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), held = new Paint(Paint.ANTI_ALIAS_FLAG),
        slice = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
        flash = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG),
        chosen = new Paint(Paint.ANTI_ALIAS_FLAG), plate = new Paint(Paint.ANTI_ALIAS_FLAG),
        pixels = new Paint(), turnArc = new Paint(Paint.ANTI_ALIAS_FLAG), gray = new Paint();
    /** The command shown above the chef, the one before it, and when it changed. */
    int shown = -1, before = -1;
    long changedAt;
    final RectF box = new RectF(), inner = new RectF(), wedge = new RectF();
    final Rect to = new Rect();
    final Bitmap[] icons = new Bitmap[PieceStick.COMMANDS.length];

    Rings(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(WIDTH); ring.setColor(0x70FFFFFF);
        held.setStyle(Paint.Style.STROKE); held.setStrokeWidth(WIDTH); held.setColor(0xE0F0C040);
        slice.setStyle(Paint.Style.FILL); slice.setColor(0x60F0C040);
        line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(6); line.setColor(0xD0F0C040);
        flash.setStyle(Paint.Style.FILL);
        turnArc.setStyle(Paint.Style.STROKE); turnArc.setStrokeWidth(ARC_WIDTH); turnArc.setColor(0xE0F0C040);
        android.graphics.ColorMatrix noColour = new android.graphics.ColorMatrix();
        noColour.setSaturation(0);
        gray.setColorFilter(new android.graphics.ColorMatrixColorFilter(noColour));
        gray.setAlpha(0x80);
        plate.setStyle(Paint.Style.FILL);
        for (Paint p : new Paint[] { label, chosen }) {
            p.setTextSize(30); p.setTextAlign(Paint.Align.CENTER); p.setShadowLayer(4, 0, 0, 0xFF000000);
        }
        label.setColor(0xD0FFFFFF);
        chosen.setColor(0xFFF0C040); chosen.setFakeBoldText(true);
        pixels.setFilterBitmap(false);   // a cursor's pixels stay square
        for (int i = 0; i < icons.length; i++) {
            try { icons[i] = BitmapFactory.decodeStream(c.getAssets().open("cursors/" + CURSORS[i] + ".png")); }
            catch (Exception none) { }
        }
        setClickable(false);
        setFocusable(false);
    }

    /** One joystick's ring: the eight segments, the slice it points in, the centre circle and the line. */
    void drawStick(Canvas canvas, float cx, float cy, float x, float y, int octant, boolean lit, Paint fill) {
        box.set(cx - RADIUS, cy - RADIUS, cx + RADIUS, cy + RADIUS);
        // Clockwise from up, as PieceStick numbers the octants; Android's
        // angles start at 3 o'clock, so up is -90.
        if (octant >= 0) {
            float r = RADIUS + WIDTH / 2;
            wedge.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawArc(wedge, -90 + octant * 45 - 22.5f, 45, true, fill);
        }
        for (int o = 0; o < 8; o++)
            canvas.drawArc(box, -90 + o * 45 - 19, 38, false, o == octant || lit ? held : ring);
        canvas.drawCircle(cx, cy, INNER, ring);
        if (Math.hypot(x - cx, y - cy) > 4) canvas.drawLine(cx, cy, x, y, line);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        PieceStick p = PieceStick.current;
        if (p == null) return;
        PieceStick.Stick m = new PieceStick.Stick(), d = new PieceStick.Stick();
        int command;
        long passedAt, actedAt;
        synchronized (p) {
            copy(p.mill, m); copy(p.chef, d);
            command = p.command; passedAt = p.passedAt; actedAt = p.actedAt;
        }
        long now = SystemClock.uptimeMillis();
        boolean animating = false;
        boolean millActs = m.octant >= 0 && !m.blocked, chefActs = d.octant >= 0 && !d.blocked;
        if (m.down()) {
            if (chefActs) canvas.saveLayer(null, gray);
            long since = now - passedAt;
            boolean flashing = passedAt != 0 && since < FLASH;
            if (flashing) {
                flash.setColor((int) (0x70 * (1 - since / (float) FLASH)) << 24 | 0xF0C040);
                canvas.drawCircle(m.cx, m.cy, RADIUS - WIDTH / 2, flash);
                animating = true;
            }
            drawStick(canvas, m.cx, m.cy, m.x, m.y, m.octant, flashing, slice);
            // The turn so far, round the small circle. The orientation runs
            // anticlockwise and Android's angles clockwise.
            double part = m.turned % PieceStick.TURN;
            if (Math.abs(part) > 2) {
                inner.set(m.cx - ARC, m.cy - ARC, m.cx + ARC, m.cy + ARC);
                canvas.drawArc(inner, -90, (float) (-part / PieceStick.TURN * 360), false, turnArc);
            }
            if (chefActs) canvas.restore();
        }
        if (command != shown) { before = shown; shown = command; changedAt = now; }
        if (d.down()) {
            if (millActs) canvas.saveLayer(null, gray);
            long since = now - actedAt;
            Paint fill = slice;
            if (actedAt != 0 && since < FLASH) {
                flash.setColor((int) (0x60 + 0x60 * (1 - since / (float) FLASH)) << 24 | 0xF0C040);
                fill = flash;
                animating = true;
            }
            drawStick(canvas, d.cx, d.cy, d.x, d.y, d.octant, false, fill);
            // The command above the ring, and the one before it on its way
            // out. Clockwise on the dial slides to the left.
            int n = PieceStick.COMMANDS.length;
            float iy = d.cy - RADIUS - WIDTH / 2 - ICON - 40;
            float t = before < 0 ? 1 : Math.min(1, (now - changedAt) / (float) FADE);
            if (t < 1) animating = true;
            int side = (before + 1) % n == shown ? 1 : -1;
            float slide = ICON * 2;
            if (before >= 0 && t < 1) drawCommand(canvas, before, d.cx - side * slide * t, iy, 1 - t);
            drawCommand(canvas, shown, d.cx + side * slide * (1 - t), iy, t);
            if (millActs) canvas.restore();
        }
        if (animating) postInvalidateOnAnimation();
    }

    /** Command I at X, Y: its cursor on a plate with its name under it, at OPACITY. */
    void drawCommand(Canvas canvas, int i, float x, float y, float opacity) {
        int a = Math.round(opacity * 255);
        if (a <= 0) return;
        int half = ICON / 2 + 8;
        if (icons[i] != null) {
            plate.setColor(0xF0C040); plate.setAlpha(Math.round(0xE0 * opacity));
            canvas.drawRoundRect(x - half, y - half, x + half, y + half, 10, 10, plate);
            to.set((int) x - ICON / 2, (int) y - ICON / 2, (int) x + ICON / 2, (int) y + ICON / 2);
            pixels.setAlpha(a);
            canvas.drawBitmap(icons[i], null, to, pixels);
            pixels.setAlpha(255);
        }
        chosen.setAlpha(a);
        canvas.drawText(PieceStick.COMMANDS[i], x, y + half + 34, chosen);
        chosen.setAlpha(255);
    }

    static void copy(PieceStick.Stick from, PieceStick.Stick to) {
        to.contact = from.contact; to.cx = from.cx; to.cy = from.cy; to.x = from.x; to.y = from.y;
        to.octant = from.octant; to.turned = from.turned;
        to.blocked = from.blocked;
    }
}

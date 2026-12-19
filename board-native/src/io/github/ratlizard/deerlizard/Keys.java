package io.github.ratlizard.deerlizard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

/**
 * A keyboard drawer at the bottom of the display, between the game's To Do
 * and Journal panels, which the maintainer asked for on 12 November 2026: as
 * high as the bottom of the conversation box at 1280x720, with Esc and the
 * function keys. At the game's 1280x720 drawn 1.5 times on the Board's
 * 1920x1080, To Do ends a quarter of the way across the display and the
 * Journal starts three quarters across, and the conversation box ends at
 * 860 of the 1080 (work/deerlog/s10.png, 12 November 2026), so the drawer
 * fills that space and covers the message and party bars while it is open.
 *
 * The pause screen's Keyboard button opens and closes it (BoardMenu), and a
 * tab above the open drawer closes it. Until 19 December 2026 the tab stood
 * there with the drawer closed too, which the maintainer found too much in
 * the way. The drawer also opens by itself
 * when the game makes a text field active, and closes when the field goes,
 * unless it was opened from the tab: the fork reports the field
 * (Native.textActive, the fork's text_focus), and the drawer asks every
 * WATCH ms.
 *
 * F1 to F10 are here because Cast has no key of its own and is not on the
 * chef (the maintainer, 18 November 2026). F1 to F10 are the Magic Buttons
 * that spells are bound to (PerformMacro, the workbench's cythera_keys.md). A key goes to the game as its Mac key code
 * and character code, held for HOLD ms, as Remote's "key" does; the game
 * reads no Shift, so a capital is sent as its character.
 *
 * Touches outside the drawer and its tab fall through to the game below.
 */
final class Keys extends View {
    /** Ms a key is held down. */
    static final long HOLD = 80;
    /** Ms between asks whether the game has a text field active. */
    static final long WATCH = 250;
    /** The drawer's top, and its sides, as fractions of the display (see above). */
    static final float TOP = 860f / 1080, LEFT = 0.25f, RIGHT = 0.75f;
    /** The tab, in display pixels. */
    static final float TAB_W = 180, TAB_H = 44;
    static final int ESC = 0x35, DELETE = 0x33, RETURN = 0x24, SPACE = 0x31;
    static final int[] F_KEYS = { 0x7A, 0x78, 0x63, 0x76, 0x60, 0x61, 0x62, 0x64, 0x65, 0x6D };

    /** A key: its label, its width in key units, its Mac key code and character, or a code below 0 for the drawer's own keys. */
    static final class Key {
        final String label; final float width; final int code, ch;
        Key(String label, float width, int code, int ch) { this.label = label; this.width = width; this.code = code; this.ch = ch; }
    }
    static final int SHIFT = -1, NUMBERS = -2;

    /** Mac key codes of the letters, digits and the punctuation used here (Inside Macintosh: Text, the US layout). */
    static int code(char c) {
        switch (Character.toLowerCase(c)) {
            case 'a': return 0x00; case 's': return 0x01; case 'd': return 0x02; case 'f': return 0x03;
            case 'h': return 0x04; case 'g': return 0x05; case 'z': return 0x06; case 'x': return 0x07;
            case 'c': return 0x08; case 'v': return 0x09; case 'b': return 0x0B; case 'q': return 0x0C;
            case 'w': return 0x0D; case 'e': return 0x0E; case 'r': return 0x0F; case 'y': return 0x10;
            case 't': return 0x11; case '1': case '!': return 0x12; case '2': return 0x13; case '3': return 0x14;
            case '4': return 0x15; case '6': return 0x16; case '5': return 0x17; case '9': case '(': return 0x19;
            case '7': return 0x1A; case '-': return 0x1B; case '8': return 0x1C; case '0': case ')': return 0x1D;
            case 'o': return 0x1F; case 'u': return 0x20; case 'i': return 0x22; case 'p': return 0x23;
            case 'l': return 0x25; case 'j': return 0x26; case '\'': case '"': return 0x27; case 'k': return 0x28;
            case ';': case ':': return 0x29; case ',': return 0x2B; case '/': case '?': return 0x2C;
            case 'n': return 0x2D; case 'm': return 0x2E; case '.': return 0x2F;
            default: return 0x31;
        }
    }

    static Key ch(char c) { return new Key(String.valueOf(c), 1, code(c), c); }
    static Key[] chars(String s) { Key[] k = new Key[s.length()]; for (int i = 0; i < k.length; i++) k[i] = ch(s.charAt(i)); return k; }
    static Key[] row(Object... parts) {
        java.util.List<Key> out = new java.util.ArrayList<>();
        for (Object p : parts) if (p instanceof Key) out.add((Key) p); else for (Key k : (Key[]) p) out.add(k);
        return out.toArray(new Key[0]);
    }

    static final Key[] TOP_ROW;
    static {
        Key[] r = new Key[12];
        r[0] = new Key("Esc", 1, ESC, 0x1B);
        for (int i = 0; i < 10; i++) r[1 + i] = new Key("F" + (i + 1), 1, F_KEYS[i], 0x10);
        r[11] = new Key("\u232B", 1, DELETE, 0x08);   // the erase-to-the-left sign
        TOP_ROW = r;
    }
    static final Key[][] LETTERS = {
        TOP_ROW,
        chars("qwertyuiop-'"),
        row(new Key("\u21E7", 1, SHIFT, 0), chars("asdfghjkl"), new Key("Return", 2, RETURN, 0x0D)),
        row(new Key("123", 1, NUMBERS, 0), chars("zxcvbnm"), new Key("space", 3, SPACE, ' '), ch('?')),
    };
    static final Key[][] FIGURES = {
        TOP_ROW,
        chars("1234567890-'"),
        row(new Key("\u21E7", 1, SHIFT, 0), chars(",.!?:;()\""), new Key("Return", 2, RETURN, 0x0D)),
        row(new Key("abc", 1, NUMBERS, 0), chars("/,.-'!?"), new Key("space", 3, SPACE, ' '), ch('?')),
    };

    final MainActivity activity;
    final Handler ui = new Handler(Looper.getMainLooper());
    final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG), down = new Paint(Paint.ANTI_ALIAS_FLAG),
        back = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    boolean open, shift, figures;
    /** Whether the game had a text field active at the last ask, and whether the drawer is open because of it. */
    boolean field, openedByField;
    Key pressed;

    final Runnable watch = new Runnable() {
        @Override public void run() {
            boolean now;
            try { now = Native.textActive(); } catch (UnsatisfiedLinkError notYet) { now = false; }
            if (now != field) {
                field = now;
                if (now && !open) { open = true; openedByField = true; Events.note("[keys] open: a text field"); invalidate(); }
                else if (!now && openedByField) { open = false; openedByField = false; Events.note("[keys] hidden: no text field"); invalidate(); }
            }
            ui.postDelayed(this, WATCH);
        }
    };

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ui.postDelayed(watch, WATCH); }
    @Override protected void onDetachedFromWindow() { ui.removeCallbacks(watch); super.onDetachedFromWindow(); }

    Keys(MainActivity a) {
        super(a);
        activity = a;
        back.setColor(0xE0201810);
        face.setColor(0xFF5A4630);
        down.setColor(0xFFF0C040);
        text.setColor(0xFFF0EDE4); text.setTextSize(26); text.setTextAlign(Paint.Align.CENTER);
    }

    float top() { return getHeight() * TOP; }
    float left() { return getWidth() * LEFT; }
    float right() { return getWidth() * RIGHT; }

    void tabRect(RectF out) {
        float cx = getWidth() / 2f, bottom = top();
        out.set(cx - TAB_W / 2, bottom - TAB_H, cx + TAB_W / 2, bottom);
    }

    /** Lays out ROWS in the drawer and returns the key at X, Y, or null; with DRAW, draws them. */
    Key layout(Canvas canvas, float x, float y) {
        Key[][] rows = figures ? FIGURES : LETTERS;
        float gap = 6, l = left() + gap, w = right() - gap - l, t = top() + gap;
        float rowH = (getHeight() - gap - t) / rows.length;
        for (int i = 0; i < rows.length; i++) {
            float units = 0;
            for (Key k : rows[i]) units += k.width;
            float unit = w / units, kx = l, ky = t + i * rowH;
            for (Key k : rows[i]) {
                r.set(kx, ky, kx + unit * k.width - gap, ky + rowH - gap);
                if (canvas != null) {
                    boolean lit = k == pressed || (k.code == SHIFT && shift);
                    canvas.drawRoundRect(r, 8, 8, lit ? down : face);
                    String label = k.label;
                    if (shift && label.length() == 1 && Character.isLetter(label.charAt(0))) label = label.toUpperCase();
                    text.setColor(lit ? 0xFF000000 : 0xFFF0EDE4);
                    canvas.drawText(label, r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2, text);
                } else if (r.contains(x, y)) return k;
                kx += unit * k.width;
            }
        }
        return null;
    }

    /** Opens or closes the drawer; from the pause screen (BoardMenu). Any thread. */
    void toggle() {
        ui.post(() -> { open = !open; openedByField = false; Events.note("[keys] " + (open ? "open" : "hidden")); invalidate(); });
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!open) return;
        tabRect(r);
        canvas.drawRoundRect(r, 10, 10, back);
        text.setColor(0xFFF0EDE4);
        canvas.drawText("Hide", r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2, text);
        canvas.drawRect(left(), top(), right(), getHeight(), back);
        layout(canvas, 0, 0);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (!open) return false;
            tabRect(r);
            if (r.contains(x, y)) { open = false; openedByField = false; Events.note("[keys] hidden"); invalidate(); return true; }
            if (y < top() || x < left() || x > right()) return false;
            Key k = layout(null, x, y);
            if (k != null) press(k);
            return true;
        }
        return open && y >= top() && x >= left() && x <= right();
    }

    void press(Key k) {
        pressed = k;
        invalidate();
        ui.postDelayed(() -> { if (pressed == k) { pressed = null; invalidate(); } }, 150);
        if (k.code == SHIFT) { shift = !shift; return; }
        if (k.code == NUMBERS) { figures = !figures; return; }
        int ch = k.ch;
        if (shift && Character.isLetter(ch)) { ch = Character.toUpperCase(ch); shift = false; }
        final int code = k.code, c = ch;
        activity.emulator.post(() -> Native.keyDown(code, c));
        ui.postDelayed(() -> activity.emulator.post(() -> Native.keyUp(code, c)), HOLD);
    }
}

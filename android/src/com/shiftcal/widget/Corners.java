package com.shiftcal.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;

/**
 * v3.30: the phone draws the widget inside a frame with rounded corners and simply cuts off whatever sits under
 * those corners. A box (day box, event block, marker, header button) that the frame would cut gets that corner
 * rounded to follow the frame instead, so it looks drawn that way. Boxes the frame does not touch stay as they are.
 *
 * Everything is in dp, measured from the widget's top-left. Radii come as 8 numbers, x then y for each corner,
 * in the order top-left, top-right, bottom-right, bottom-left (the same order as Path.addRoundRect).
 */
final class Corners {
    final float W, H, R;
    Corners(float W, float H, float R) { this.W = W; this.H = H; this.R = R; }

    /** The frame's corner size in dp: a setting (0 off, -1 the phone's own value), else 25 dp, measured on Ben's Samsung. */
    static float radius(android.content.Context c, Prefs p) {
        int v = p.i("wcr", 25);
        if (v == 0) return 0;
        if (v > 0) return Math.min(48, v);
        try {
            float d = c.getResources().getDisplayMetrics().density;
            float sys = c.getResources().getDimension(android.R.dimen.system_app_widget_background_radius) / d;
            if (sys >= 4 && sys <= 48) return sys;
        } catch (Throwable ignored) { }
        return 25;
    }

    /** Is a box corner this far in from the two frame edges cut off? The outline is allowed to lose up to about half a line. */
    private boolean cut(float dx, float dy) {
        if (R <= 0 || dx >= R || dy >= R) return false;
        return Math.hypot(R - dx, R - dy) > R - 1.2f;
    }

    /** Quick test: does the box reach into any corner zone at all? */
    boolean near(float x0, float y0, float x1, float y1) {
        if (R <= 0) return false;
        boolean l = x0 < R, r = W - x1 < R, t = y0 < R, b = H - y1 < R;
        return (l || r) && (t || b);
    }

    /**
     * Corner radii for a box, or null when the frame cuts none of its corners. Corners that are not cut keep
     * {@code base}. A cut corner gets the frame's curve, moved in by the box's distance from each edge, so the
     * two curves run side by side.
     */
    float[] radii(float x0, float y0, float x1, float y1, float base) {
        if (R <= 0 || x1 - x0 < 2 || y1 - y0 < 2) return null;
        float[] in = { x0, y0, W - x1, y0, W - x1, H - y1, x0, H - y1 };
        float[] r = new float[8]; boolean any = false;
        for (int k = 0; k < 4; k++) {
            float dx = in[k * 2], dy = in[k * 2 + 1];
            if (cut(dx, dy)) { r[k * 2] = Math.max(base, R - Math.max(0, dx)); r[k * 2 + 1] = Math.max(base, R - Math.max(0, dy)); any = true; }
            else { r[k * 2] = base; r[k * 2 + 1] = base; }
        }
        if (!any) return null;
        fit(r, x1 - x0, y1 - y0);
        return r;
    }

    /** Shrinks the radii together so neighbouring corners never overlap (as CSS does). */
    static void fit(float[] r, float w, float h) {
        float f = 1;
        f = Math.min(f, w / Math.max(1e-3f, r[0] + r[2]));
        f = Math.min(f, w / Math.max(1e-3f, r[6] + r[4]));
        f = Math.min(f, h / Math.max(1e-3f, r[1] + r[7]));
        f = Math.min(f, h / Math.max(1e-3f, r[3] + r[5]));
        if (f < 1) for (int i = 0; i < 8; i++) r[i] *= f;
    }

    /** "Pill" and other huge settings mean half the short side. */
    static float base(float rDp, float w, float h) { return rDp >= 25 ? Math.min(w, h) / 2f : Math.min(rDp, Math.min(w, h) / 2f); }

    static float[] scaled(float[] r, float k) { float[] o = new float[8]; for (int i = 0; i < 8; i++) o[i] = r[i] * k; return o; }

    static Path path(float x0, float y0, float x1, float y1, float[] rPx) {
        Path p = new Path();
        p.addRoundRect(new RectF(x0, y0, x1, y1), rPx, Path.Direction.CW);
        return p;
    }

    /** A plain white shape of the box at screen resolution, tinted later by the widget like the usual shape drawables. */
    static Bitmap shape(float wDp, float hDp, float[] rDp, float d) {
        int Wp = Math.max(2, Math.round(wDp * d)), Hp = Math.max(2, Math.round(hDp * d));
        Bitmap b = Bitmap.createBitmap(Wp, Hp, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG); pt.setColor(0xFFFFFFFF);
        float kx = Wp / wDp, ky = Hp / hDp;
        float[] r = new float[8];
        for (int i = 0; i < 8; i += 2) { r[i] = rDp[i] * kx; r[i + 1] = rDp[i + 1] * ky; }
        cv.drawPath(path(0, 0, Wp, Hp, r), pt);
        return b;
    }

    /**
     * v3.32: the soft shadow under a block whose corner the frame cuts, drawn like the sh*_r*.9.png pictures
     * (tools/make_shadows.py): the block's shape moved down by {@code liftDp} with radii {@code rCast}, blurred, with the
     * block's own colour area (radii {@code rFill}, {@code liftDp} shorter) cut out. Alpha only; black when shown.
     */
    static Bitmap shadow(float wDp, float hDp, float[] rFill, float[] rCast, float liftDp, float blurDp, float d) {
        int Wp = Math.max(2, Math.round(wDp * d)), Hp = Math.max(2, Math.round(hDp * d));
        Bitmap b = Bitmap.createBitmap(Wp, Hp, Bitmap.Config.ALPHA_8);
        Canvas cv = new Canvas(b);
        float L = liftDp * d, kx = Wp / wDp, ky = Hp / hDp;
        float[] rc = new float[8], rf = new float[8];
        for (int i = 0; i < 8; i += 2) { rc[i] = rCast[i] * kx; rc[i + 1] = rCast[i + 1] * ky; rf[i] = rFill[i] * kx; rf[i + 1] = rFill[i + 1] * ky; }
        fit(rc, Wp, Hp - L); fit(rf, Wp, Hp - L);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG); pt.setColor(0xFF000000);
        float sigma = blurDp * d;   // Skia turns a blur radius r into sigma 0.57735 r + 0.5
        if (sigma > 0.6f) pt.setMaskFilter(new android.graphics.BlurMaskFilter((sigma - 0.5f) / 0.57735f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        cv.drawPath(path(0, L, Wp, Hp, rc), pt);
        Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        cv.drawPath(path(0, 0, Wp, Hp - L, rf), clear);
        return b;
    }

    /**
     * For pen linework already drawn square at a cut corner: rubs out what lies outside the new curve (the
     * corner's square, reaching a pen width past the box) and draws the curve in its place.
     * Box and radii in pixels. Only corners with both radii above zero and {@code which[k]} set are touched.
     */
    static void roundOff(Canvas cv, Paint pen, float x0, float y0, float x1, float y1, float[] rPx, boolean[] which, float w) {
        Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        float ext = Math.max(1, w * 1.5f);
        for (int k = 0; k < 4; k++) {
            if (which != null && !which[k]) continue;
            float rx = rPx[k * 2], ry = rPx[k * 2 + 1];
            if (rx < 1 || ry < 1) continue;
            RectF sq, oval; float start;
            switch (k) {
                case 0: sq = new RectF(x0 - ext, y0 - ext, x0 + rx, y0 + ry); oval = new RectF(x0, y0, x0 + 2 * rx, y0 + 2 * ry); start = 180; break;
                case 1: sq = new RectF(x1 - rx, y0 - ext, x1 + ext, y0 + ry); oval = new RectF(x1 - 2 * rx, y0, x1, y0 + 2 * ry); start = 270; break;
                case 2: sq = new RectF(x1 - rx, y1 - ry, x1 + ext, y1 + ext); oval = new RectF(x1 - 2 * rx, y1 - 2 * ry, x1, y1); start = 0; break;
                default: sq = new RectF(x0 - ext, y1 - ry, x0 + rx, y1 + ext); oval = new RectF(x0, y1 - 2 * ry, x0 + 2 * rx, y1); start = 90; break;
            }
            Path out = new Path(); out.addRect(sq, Path.Direction.CW);
            Path in = new Path(); in.addOval(oval, Path.Direction.CW);
            out.op(in, Path.Op.DIFFERENCE);
            cv.drawPath(out, clear);
            Paint p = new Paint(pen); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(0.5f, w));
            cv.drawArc(oval, start, 90, false, p);
        }
    }

    /** Which corners differ from the plain radius (those are the cut ones). */
    static boolean[] which(float[] r, float base) {
        boolean[] o = new boolean[4];
        for (int k = 0; k < 4; k++) o[k] = Math.abs(r[k * 2] - base) > 0.01f || Math.abs(r[k * 2 + 1] - base) > 0.01f;
        return o;
    }
}

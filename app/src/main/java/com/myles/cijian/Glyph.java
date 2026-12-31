package com.myles.cijian;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/** 24-unit pen drawings. Geometry is built once per drawable and never references the host view. */
final class Glyph extends Drawable {
    private final int size;
    private final int inkAlpha;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lines = new Path();
    private final Path solids = new Path();
    private int alpha = 255;

    static Drawable of(Context c, String name, int dp, int color) {
        return new Glyph(name, dp, Math.max(1, Ui.dp(c, dp)), color);
    }

    static void left(TextView v, String name, int dp, int color, int gapDp) {
        Drawable[] other = v.getCompoundDrawablesRelative();
        v.setCompoundDrawablesRelative(of(v.getContext(), name, dp, color), other[1], other[2], other[3]);
        v.setCompoundDrawablePadding(Ui.dp(v.getContext(), gapDp));
    }

    static ImageView view(Context c, String name, int dp, int color) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(of(c, name, dp, color));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private Glyph(String name, int dp, int pixels, int ink) {
        size = pixels;
        inkAlpha = Color.alpha(ink);
        pen.setColor(ink);
        pen.setStrokeWidth(dp <= 16 ? 1.95f : 1.8f);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        setBounds(0, 0, size, size);
        sketch(name);
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getAlpha() { return alpha; }
    @Override public void setAlpha(int value) {
        if (value == alpha) return;
        alpha = value;
        pen.setAlpha((value * inkAlpha + 127) / 255);
        invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter filter) {
        pen.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float scale = Math.min(b.width(), b.height()) / 24f;
        int saved = canvas.save();
        canvas.translate(b.exactCenterX() - 12 * scale, b.exactCenterY() - 12 * scale);
        canvas.scale(scale, scale);
        if (!solids.isEmpty()) {
            pen.setStyle(Paint.Style.FILL);
            canvas.drawPath(solids, pen);
        }
        if (!lines.isEmpty()) {
            pen.setStyle(Paint.Style.STROKE);
            canvas.drawPath(lines, pen);
        }
        canvas.restoreToCount(saved);
    }

    private void stroke(float x, float y, float... points) {
        lines.moveTo(x, y);
        for (int i = 0; i < points.length; i += 2) lines.lineTo(points[i], points[i + 1]);
    }
    private void arc(float x, float y, float r, float start, float sweep) {
        lines.arcTo(x - r, y - r, x + r, y + r, start, sweep, true);
    }
    private void ring(float x, float y, float r) {
        lines.addCircle(x, y, r, Path.Direction.CW);
    }
    private void dot(float x, float y, float r) {
        solids.addCircle(x, y, r, Path.Direction.CW);
    }
    private void box(float left, float top, float right, float bottom, float radius) {
        lines.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW);
    }
    private void star(Path path) {
        for (int i = 0; i < 10; i++) {
            double angle = i * Math.PI / 5;
            float r = i % 2 == 0 ? 10.3f : 5.6f;
            float x = 12 + r * (float) Math.sin(angle);
            float y = 12.8f - r * (float) Math.cos(angle);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
    }

    private void sketch(String name) {
        switch (name) {
            case "book":
                // The bottom edges of both pages follow the curve at the binding.
                lines.moveTo(12, 6);
                lines.quadTo(8, 3.4f, 3.4f, 4.5f);
                lines.quadTo(2.4f, 4.7f, 2.4f, 5.8f);
                lines.lineTo(2.4f, 17.6f);
                lines.quadTo(2.4f, 18.9f, 3.7f, 18.6f);
                lines.quadTo(8, 17.6f, 12, 20);
                lines.quadTo(16, 17.6f, 20.3f, 18.6f);
                lines.quadTo(21.6f, 18.9f, 21.6f, 17.6f);
                lines.lineTo(21.6f, 5.8f);
                lines.quadTo(21.6f, 4.7f, 20.6f, 4.5f);
                lines.quadTo(16, 3.4f, 12, 6);
                lines.close();
                stroke(12, 6, 12, 20);
                stroke(17, 4.5f, 17, 9);
                break;
            case "library":
                box(2.5f, 5, 7, 20.5f, 1.2f);
                stroke(3, 9, 6.5f, 9);
                stroke(10.6f, 3.6f, 10.6f, 20.5f);
                stroke(13.8f, 6.3f, 17.9f, 5.2f, 21.8f, 19.3f, 17.7f, 20.5f);
                lines.close();
                break;
            case "review":
                arc(12, 12, 9.1f, 203, 308);
                stroke(3, 3.7f, 3.3f, 8.6f, 8, 8);
                stroke(12, 7.5f, 12, 12.3f, 15.2f, 14.1f);
                break;
            case "settings":
                for (int tooth = 0; tooth < 8; tooth++) {
                    for (int i = 0; i < 4; i++) {
                        double a = Math.toRadians(tooth * 45 + (i == 0 ? -15 : i == 1 ? -8 : i == 2 ? 8 : 15));
                        float r = (i == 1 || i == 2) ? 9.9f : 8;
                        float x = 12 + r * (float) Math.cos(a);
                        float y = 12 + r * (float) Math.sin(a);
                        if (i == 0 && tooth == 0) lines.moveTo(x, y); else lines.lineTo(x, y);
                    }
                }
                lines.close();
                ring(12, 12, 3.3f);
                break;
            case "float":
                stroke(2.4f, 8.5f, 2.4f, 18.6f);
                lines.quadTo(2.4f, 21, 4.8f, 21);
                lines.lineTo(15.3f, 21);
                stroke(12, 4, 8.6f, 4);
                lines.quadTo(6.5f, 4, 6.5f, 6.2f);
                lines.lineTo(6.5f, 14.8f);
                lines.quadTo(6.5f, 17, 8.6f, 17);
                lines.lineTo(18.6f, 17);
                lines.quadTo(20.7f, 17, 20.7f, 14.8f);
                lines.lineTo(20.7f, 11.5f);
                stroke(13, 11, 21.2f, 2.8f);
                stroke(16, 2.8f, 21.2f, 2.8f, 21.2f, 8);
                break;
            case "cards":
                box(2.5f, 8.2f, 21.5f, 20.5f, 2.5f);
                stroke(5, 4.2f, 19, 4.2f);
                stroke(7, 13, 13, 13);
                break;
            case "target":
                arc(11.3f, 12.7f, 9, -16, 301);
                arc(11.3f, 12.7f, 4.9f, 5, 260);
                stroke(11.3f, 12.7f, 18, 6);
                stroke(17, 7, 17.5f, 4, 20, 1.8f, 20, 4, 22.2f, 4, 20, 6.5f, 17, 7);
                break;
            case "star": star(lines); break;
            case "starFill": star(solids); break;
            case "check": stroke(4, 12, 9.4f, 17.4f, 20.3f, 6.5f); break;
            case "checkCircle":
                ring(12, 12, 9.2f);
                stroke(7.8f, 12.2f, 10.8f, 15.2f, 16.5f, 9.3f);
                break;
            case "calendar":
                box(3, 4.8f, 21, 21, 3);
                stroke(3.2f, 10, 20.8f, 10);
                stroke(8, 2.4f, 8, 7);
                stroke(16, 2.4f, 16, 7);
                dot(8, 14.9f, 1.25f);
                dot(12, 14.9f, 1.25f);
                break;
            case "clock":
                ring(12, 12, 9.3f);
                stroke(12, 6.8f, 12, 12, 15.8f, 14.5f);
                break;
            case "sun":
                ring(12, 12, 4.9f);
                for (int i = 0; i < 8; i++) {
                    float x = (float) Math.cos(i * Math.PI / 4);
                    float y = (float) Math.sin(i * Math.PI / 4);
                    stroke(12 + 8.3f * x, 12 + 8.3f * y, 12 + 10.2f * x, 12 + 10.2f * y);
                }
                break;
            case "moon":
                lines.moveTo(10, 2.8f);
                lines.cubicTo(-1.3f, 5.7f, 1.1f, 21.4f, 12.5f, 21.4f);
                lines.quadTo(19.7f, 21.4f, 21.7f, 14.5f);
                lines.cubicTo(14.6f, 17.3f, 7.2f, 10.5f, 10, 2.8f);
                lines.close();
                break;
            case "voice":
                stroke(2.5f, 9, 6, 9, 11.2f, 4.8f, 11.2f, 19.2f, 6, 15, 2.5f, 15);
                lines.close();
                arc(11.3f, 12, 5.4f, -40, 80);
                arc(11.3f, 12, 9.7f, -42, 84);
                break;
            case "play":
                solids.moveTo(6, 5);
                solids.quadTo(6, 2.6f, 8.2f, 3.9f);
                solids.lineTo(19.6f, 10.7f);
                solids.quadTo(21.7f, 12, 19.6f, 13.3f);
                solids.lineTo(8.2f, 20.1f);
                solids.quadTo(6, 21.4f, 6, 19);
                solids.close();
                break;
            case "pause":
                solids.addRoundRect(5.5f, 4, 10, 20, 1.4f, 1.4f, Path.Direction.CW);
                solids.addRoundRect(14, 4, 18.5f, 20, 1.4f, 1.4f, Path.Direction.CW);
                break;
            case "next":
            case "chevron": stroke(9, 5.5f, 15.5f, 12, 9, 18.5f); break;
            case "prev": stroke(15, 5.5f, 8.5f, 12, 15, 18.5f); break;
            case "close":
                stroke(5.5f, 5.5f, 18.5f, 18.5f);
                stroke(18.5f, 5.5f, 5.5f, 18.5f);
                break;
            case "lock":
            case "unlock":
                box(4.6f, 10.2f, 19.4f, 21, 2.7f);
                stroke(7.6f, 10, 7.6f, 7);
                lines.cubicTo(7.6f, 1.2f, 16.4f, 1.2f, 16.4f, 7);
                if (name.equals("lock")) lines.lineTo(16.4f, 10);
                stroke(12, 14.6f, 12, 16.8f);
                break;
            case "dot": dot(12, 12, 4.3f); break;
            case "minus": stroke(4, 12, 20, 12); break;
            case "plus":
                stroke(4, 12, 20, 12);
                stroke(12, 4, 12, 20);
                break;
            case "search":
                ring(10.3f, 10.3f, 7.2f);
                stroke(15.5f, 15.5f, 21, 21);
                break;
            case "sliders":
                stroke(3, 7.5f, 7, 7.5f);
                ring(9.5f, 7.5f, 2.5f);
                stroke(12, 7.5f, 21, 7.5f);
                stroke(3, 16.5f, 12, 16.5f);
                ring(14.5f, 16.5f, 2.5f);
                stroke(17, 16.5f, 21, 16.5f);
                break;
            case "down": stroke(5.5f, 9, 12, 15.5f, 18.5f, 9); break;
            case "back":
                stroke(10.5f, 5.5f, 4, 12, 10.5f, 18.5f);
                stroke(4, 12, 20, 12);
                break;
            case "arrow":
                stroke(13.5f, 5.5f, 20, 12, 13.5f, 18.5f);
                stroke(20, 12, 4, 12);
                break;
            case "palette":
                lines.moveTo(12, 21.6f);
                lines.cubicTo(6.6f, 21.6f, 2.4f, 17.7f, 2.4f, 12.5f);
                lines.cubicTo(2.4f, 6.8f, 6.8f, 2.7f, 12.1f, 2.7f);
                lines.cubicTo(17.6f, 2.7f, 21.6f, 6.4f, 21.6f, 11.5f);
                lines.cubicTo(21.6f, 16.5f, 17.7f, 15.1f, 15.8f, 15.4f);
                lines.cubicTo(11.8f, 15.9f, 16.8f, 21.6f, 12, 21.6f);
                lines.close();
                dot(7, 11.2f, 1.35f);
                dot(10.8f, 7.4f, 1.35f);
                dot(16, 8.7f, 1.35f);
                break;
            case "backup":
                box(3.4f, 7.7f, 20.6f, 20.7f, 2.6f);
                stroke(5.6f, 3.7f, 18.4f, 3.7f);
                stroke(8.5f, 14.6f, 12, 11.2f, 15.5f, 14.6f);
                stroke(12, 11.2f, 12, 17.4f);
                break;
            case "help":
                ring(12, 12, 9.4f);
                lines.moveTo(8.9f, 9.1f);
                lines.cubicTo(9.6f, 5.7f, 15.4f, 5.9f, 15.2f, 9.8f);
                lines.cubicTo(15.1f, 12, 12, 11.9f, 12, 14.1f);
                dot(12, 17.2f, 1.12f);
                break;
            case "tools":
                lines.moveTo(20.6f, 7);
                lines.cubicTo(22.3f, 12, 17.8f, 15.4f, 13.1f, 14.2f);
                lines.lineTo(6.5f, 20.7f);
                lines.cubicTo(4.4f, 22.8f, 1.2f, 19.6f, 3.3f, 17.5f);
                lines.lineTo(9.9f, 10.9f);
                lines.cubicTo(8.5f, 6.2f, 12.1f, 1.8f, 17, 3.4f);
                stroke(17, 3.4f, 13.6f, 6.8f, 17.2f, 10.4f, 20.6f, 7);
                break;
            case "globe":
                ring(12, 12, 9.3f);
                lines.addOval(8.1f, 2.8f, 15.9f, 21.2f, Path.Direction.CW);
                stroke(3, 12, 21, 12);
                break;
            case "edit":
                stroke(3, 21, 4.2f, 15.8f, 16.4f, 3.6f);
                lines.quadTo(18, 2, 19.6f, 3.6f);
                lines.lineTo(20.4f, 4.4f);
                lines.quadTo(22, 6, 20.4f, 7.6f);
                lines.lineTo(8.2f, 19.8f);
                lines.close();
                stroke(14.1f, 5.9f, 18.1f, 9.9f);
                stroke(13, 20.8f, 21, 20.8f);
                break;
            case "chart":
                box(3, 12, 6.5f, 20, 1);
                box(10.3f, 4, 13.8f, 20, 1);
                box(17.5f, 8.5f, 21, 20, 1);
                break;
            case "layers":
                stroke(2, 7, 12, 2.6f, 22, 7, 12, 11.5f);
                lines.close();
                stroke(2, 12, 12, 16.4f, 22, 12);
                stroke(2, 16.9f, 12, 21.3f, 22, 16.9f);
                break;
            case "headphones":
                arc(12, 12.5f, 9, 180, 180);
                box(3, 12.5f, 8.1f, 20.4f, 2);
                box(15.9f, 12.5f, 21, 20.4f, 2);
                stroke(3, 12.5f, 3, 15);
                stroke(21, 12.5f, 21, 15);
                break;
            case "repeat":
                stroke(3, 10, 3, 9.1f);
                lines.quadTo(3, 6, 6.1f, 6);
                lines.lineTo(19.5f, 6);
                stroke(16.5f, 2.5f, 20, 6, 16.5f, 9.5f);
                stroke(21, 14, 21, 14.9f);
                lines.quadTo(21, 18, 17.9f, 18);
                lines.lineTo(4.5f, 18);
                stroke(7.5f, 14.5f, 4, 18, 7.5f, 21.5f);
                break;
            case "quiz":
                box(4, 3, 20, 21, 2.5f);
                stroke(8, 9, 10.3f, 11.3f, 15.7f, 6.6f);
                stroke(8, 16.2f, 16, 16.2f);
                break;
            case "eye":
                lines.moveTo(2, 12);
                lines.cubicTo(6.6f, 2.8f, 17.4f, 2.8f, 22, 12);
                lines.cubicTo(17.4f, 21.2f, 6.6f, 21.2f, 2, 12);
                lines.close();
                ring(12, 12, 3);
                break;
            case "bulb":
                lines.moveTo(9, 17.4f);
                lines.cubicTo(9, 14.4f, 5, 13.3f, 5, 9);
                lines.cubicTo(5, 0, 19, 0, 19, 9);
                lines.cubicTo(19, 13.3f, 15, 14.4f, 15, 17.4f);
                lines.close();
                stroke(10, 21.5f, 14, 21.5f);
                break;
            case "bolt":
                stroke(13.5f, 2, 4, 13.2f, 10.4f, 13.2f, 10, 22, 20, 10, 13.2f, 10);
                lines.close();
                break;
            case "heart":
                lines.moveTo(12, 20.7f);
                lines.cubicTo(10.2f, 19.1f, 2.4f, 14.4f, 2.4f, 9);
                lines.cubicTo(2.4f, 3.5f, 9, 1.8f, 12, 6.9f);
                lines.cubicTo(15, 1.8f, 21.6f, 3.5f, 21.6f, 9);
                lines.cubicTo(21.6f, 14.4f, 13.8f, 19.1f, 12, 20.7f);
                lines.close();
                break;
            case "info":
            default:
                ring(12, 12, 9.3f);
                dot(12, 7.7f, 1.2f);
                stroke(11, 11.4f, 12, 11.4f, 12, 16.7f, 13.4f, 16.7f);
                break;
        }
    }
}

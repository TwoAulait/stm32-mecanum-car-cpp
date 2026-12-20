package app.cubeshuttle.remote;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

final class ControlIcon extends Drawable {
    enum Kind { BLUETOOTH, PARK, LIMIT_SPEED, FIXED_SPEED, TURN_LEFT, TURN_RIGHT, IMU, IMU_WARNING, HEADING, LATERAL, WHEEL_WARNING, JOYSTICK, RPM, SPEED_SETTING }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Kind kind;
    private final int color;
    private final int size;

    ControlIcon(Kind kind, int color, int size) {
        this.kind = kind;
        this.color = color;
        this.size = size;
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / 32f, bounds.height() / 32f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if (kind == Kind.BLUETOOTH) {
            // 电源环表示点按连接，环中的蓝牙符号与连接状态同色。
            canvas.drawArc(5, 5, 27, 27, -45, 270, false, paint);
            canvas.drawLine(16, 1.8f, 16, 6, paint);
            paint.setStrokeWidth(1.5f);
            Path symbol = new Path();
            symbol.moveTo(12, 12);
            symbol.lineTo(20, 19);
            symbol.lineTo(16, 23);
            symbol.lineTo(16, 9);
            symbol.lineTo(20, 13);
            symbol.lineTo(12, 20);
            canvas.drawPath(symbol, paint);
        } else if (kind == Kind.PARK) {
            canvas.drawCircle(16, 16, 8.7f, paint);
            canvas.drawArc(3, 3, 29, 29, 144, 72, false, paint);
            canvas.drawArc(3, 3, 29, 29, -36, 72, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(12);
            canvas.drawText("P", 16, 20.3f, paint);
        } else if (kind == Kind.TURN_LEFT || kind == Kind.TURN_RIGHT) {
            if (kind == Kind.TURN_LEFT) {
                canvas.translate(32, 0);
                canvas.scale(-1, 1);
            }
            paint.setStrokeWidth(1.65f);
            Path arrow = new Path();
            arrow.moveTo(3, 11);
            arrow.cubicTo(10, 1, 23, 2, 27, 12);
            arrow.cubicTo(30, 18, 27, 23, 23.5f, 26);
            arrow.lineTo(26, 28.8f);
            arrow.lineTo(16.3f, 30);
            arrow.lineTo(17.3f, 20.6f);
            arrow.lineTo(20, 23);
            arrow.cubicTo(24, 19, 23.8f, 14.6f, 20.6f, 11);
            arrow.cubicTo(16, 6.5f, 10, 7.7f, 6.3f, 13.6f);
            arrow.close();
            canvas.drawPath(arrow, paint);
        } else if (kind == Kind.LIMIT_SPEED) {
            drawSpeedLimit(canvas);
        } else if (kind == Kind.FIXED_SPEED) {
            drawFixedSpeed(canvas);
        } else {
            drawDashboardIcon(canvas);
        }
        canvas.restore();
    }

    private void drawDashboardIcon(Canvas canvas) {
        switch (kind) {
            case IMU:
            case IMU_WARNING:
                canvas.drawRoundRect(6, 6, 26, 26, 4, 4, paint);
                for (int i = 10; i <= 22; i += 6) {
                    canvas.drawLine(i, 3, i, 6, paint);
                    canvas.drawLine(i, 26, i, 29, paint);
                    canvas.drawLine(3, i, 6, i, paint);
                    canvas.drawLine(26, i, 29, i, paint);
                }
                drawImuLetters(canvas);
                paint.setStyle(Paint.Style.FILL);
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextAlign(Paint.Align.CENTER);
                if (kind == Kind.IMU_WARNING) {
                    paint.setColor(0xfff4f6fb);
                    canvas.drawCircle(27, 25, 5, paint);
                    paint.setColor(color);
                    canvas.drawCircle(27, 25, 4.2f, paint);
                    paint.setColor(0xfffdfdfd);
                    paint.setTextSize(7);
                    canvas.drawText("!", 27, 27.5f, paint);
                }
                break;
            case HEADING:
                canvas.drawCircle(16, 16, 12, paint);
                canvas.drawLine(16, 2, 16, 6, paint);
                canvas.drawLine(16, 26, 16, 30, paint);
                canvas.drawLine(2, 16, 6, 16, paint);
                canvas.drawLine(26, 16, 30, 16, paint);
                Path correction = new Path();
                correction.moveTo(23.5f, 19.5f);
                correction.cubicTo(25.5f, 16, 24, 12.5f, 21, 10.5f);
                correction.moveTo(24.1f, 10.2f);
                correction.lineTo(21, 10.5f);
                correction.lineTo(21.9f, 13.4f);
                canvas.drawPath(correction, paint);
                fillPolygon(canvas, 16, 8.5f, 10.8f, 22, 16, 18.8f, 21.2f, 22);
                break;
            case LATERAL:
                canvas.drawLine(3, 3, 3, 29, paint);
                canvas.drawLine(29, 3, 29, 29, paint);
                canvas.drawRoundRect(7, 6, 18, 26, 3.8f, 3.8f, paint);
                canvas.drawArc(8.5f, 10, 16.5f, 14, 200, 140, false, paint);
                canvas.drawArc(8.5f, 18, 16.5f, 22, 20, 140, false, paint);
                canvas.drawLine(20.5f, 16, 25.2f, 16, paint);
                canvas.drawLine(23.5f, 13.8f, 25.7f, 16, paint);
                canvas.drawLine(25.7f, 16, 23.5f, 18.2f, paint);
                break;
            case WHEEL_WARNING:
                canvas.drawCircle(16, 16, 11, paint);
                canvas.drawLine(16, 10, 16, 17, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(16, 21.5f, 1.15f, paint);
                break;
            case JOYSTICK:
                canvas.drawCircle(16, 16, 12, paint);
                canvas.drawLine(12, 16, 20, 16, paint);
                canvas.drawLine(16, 12, 16, 20, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(18, 13, 3.8f, paint);
                break;
            case RPM:
                canvas.drawLine(16, 6, 16, 26, paint);
                canvas.drawLine(11, 11, 16, 6, paint);
                canvas.drawLine(16, 6, 21, 11, paint);
                break;
            case SPEED_SETTING:
                drawSpeedometer(canvas, paint, color);
                break;
            default:
                break;
        }
    }

    // Fixed glyph outlines give both IMU states equal gaps at dashboard scale.
    private void drawImuLetters(Canvas canvas) {
        paint.setStrokeWidth(1.3f);
        Path letters = new Path();
        letters.moveTo(9.3f, 12.9f);
        letters.lineTo(9.3f, 19.1f);
        letters.moveTo(12.2f, 19.1f);
        letters.lineTo(12.2f, 12.9f);
        letters.lineTo(14.1f, 16.5f);
        letters.lineTo(16, 12.9f);
        letters.lineTo(16, 19.1f);
        letters.moveTo(18.9f, 12.9f);
        letters.lineTo(18.9f, 17.2f);
        letters.cubicTo(18.9f, 19.8f, 22.7f, 19.8f, 22.7f, 17.2f);
        letters.lineTo(22.7f, 12.9f);
        canvas.drawPath(letters, paint);
    }

    private void fillPolygon(Canvas canvas, float x1, float y1, float x2, float y2,
                             float x3, float y3, float x4, float y4) {
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.lineTo(x4, y4);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, paint);
    }

    private void drawSpeedLimit(Canvas canvas) {
        // 参照仪表中的 LIM 图形，左侧保留圆弧与短指针，字标放在右侧。
        paint.setStrokeWidth(1.9f);
        canvas.drawArc(2.6f, 7.2f, 20.2f, 24.8f, 134, 177, false, paint);

        paint.setStyle(Paint.Style.FILL);
        Path needle = new Path();
        needle.moveTo(7.8f, 12.2f);
        needle.lineTo(13.1f, 15.2f);
        needle.lineTo(13.1f, 16.8f);
        needle.lineTo(11.5f, 17.0f);
        needle.close();
        canvas.drawPath(needle, paint);

        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(9.6f);
        float labelStart = 14.5f;
        float labelWidth = paint.measureText("LIM");
        paint.setTextSize(9.6f * Math.min(1f, (31 - labelStart) / labelWidth));
        canvas.drawText("LIM", labelStart, 23.6f, paint);
    }

    private void drawFixedSpeed(Canvas canvas) {
        final float centerX = 16;
        final float centerY = 19;
        final float radius = 10.4f;
        paint.setStrokeWidth(1.85f);
        canvas.drawArc(centerX - radius, centerY - radius, centerX + radius, centerY + radius,
                133, 274, false, paint);

        // 刻线沿半径布置。
        for (int degrees = 180; degrees <= 360; degrees += 45) {
            double angle = Math.toRadians(degrees);
            float x = (float) Math.cos(angle), y = (float) Math.sin(angle);
            canvas.drawLine(centerX + radius * x, centerY + radius * y,
                    centerX + 8 * x, centerY + 8 * y, paint);
        }
        canvas.drawLine(centerX, centerY, 13.3f, 12.7f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(centerX, centerY, 1.5f, paint);

        // 箭头与圆弧的间距约为外径的 5%，随图标等比缩放。
        Path arrow = new Path();
        arrow.moveTo(7.5f, 2.6f);
        arrow.lineTo(9.6f, 1.5f);
        arrow.lineTo(11.0f, 4.5f);
        arrow.lineTo(12.5f, 3.8f);
        arrow.lineTo(11.1f, 7.4f);
        arrow.lineTo(7.1f, 6.3f);
        arrow.lineTo(8.9f, 5.5f);
        arrow.close();
        canvas.drawPath(arrow, paint);
    }

    static void drawSpeedometer(Canvas canvas, Paint paint, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawArc(4.5f, 6, 27.5f, 29, 155, 230, false, paint);
        canvas.drawLine(16, 17.5f, 23, 11.5f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(16, 17.5f, 2.4f, paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
}

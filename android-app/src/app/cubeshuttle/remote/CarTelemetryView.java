package app.cubeshuttle.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;

final class CarTelemetryView extends View {
    private static final int DARK = 0xff202336;
    private static final int BLUE = 0xff455a9c;
    private static final int[] FORWARD_SIGN = {1, -1, -1, 1};
    private static final String[] WHEEL_NAMES = {"左前", "右前", "左后", "右后"};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path nose = new Path();
    private final float[] rpm = new float[4];
    private final float[] rollerOffset = new float[4];
    private final String[] rpmText = new String[4];
    private boolean hasSpeeds;
    private boolean connected;
    private boolean headingValid;
    private boolean headingActive;
    private boolean lateralActive;
    private int wheelFaultMask = -1;
    private boolean parked = true;
    private DriveCommand.SpeedMode speedMode = DriveCommand.SpeedMode.NORMAL;
    private int modeSetting;
    private char motionDirection = 'S';
    private int speedPercent;
    private final Path motionArrow = new Path();
    private final Typeface speedTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int GREEN = 0xff17673d;
    private static final int AMBER = 0xffb67500;
    private static final int RED = 0xffa52d35;
    private final ControlIcon limitBadge = new ControlIcon(ControlIcon.Kind.LIMIT_SPEED, GREEN, 23);
    private final ControlIcon fixedBadge = new ControlIcon(ControlIcon.Kind.FIXED_SPEED, GREEN, 25);
    private final ControlIcon imuBadge = new ControlIcon(ControlIcon.Kind.IMU, GREEN, 23);
    private final ControlIcon imuWarning = new ControlIcon(ControlIcon.Kind.IMU_WARNING, AMBER, 23);
    private final ControlIcon headingBadge = new ControlIcon(ControlIcon.Kind.HEADING, GREEN, 23);
    private final ControlIcon lateralBadge = new ControlIcon(ControlIcon.Kind.LATERAL, GREEN, 23);
    private final ControlIcon wheelWarning = new ControlIcon(ControlIcon.Kind.WHEEL_WARNING, RED, 13);
    private long lastFrameMs;

    CarTelemetryView(Context context) {
        super(context);
        clearSpeeds();
        nose.moveTo(165, 35);
        nose.lineTo(157, 46);
        nose.lineTo(173, 46);
        nose.close();
    }

    void setDashboard(boolean connected, boolean parked, DriveCommand.SpeedMode mode,
                      char direction, int percent, int setting) {
        if (this.connected == connected && this.parked == parked && speedMode == mode && modeSetting == setting
                && motionDirection == direction && speedPercent == percent) return;
        this.connected = connected;
        this.parked = parked;
        speedMode = mode;
        modeSetting = setting;
        motionDirection = direction;
        speedPercent = percent;
        invalidate();
    }

    void setSpeeds(int[] telemetry) {
        hasSpeeds = true;
        StringBuilder description = new StringBuilder("四轮实测转速");
        for (int wheel = 0; wheel < rpm.length; wheel++) {
            // 原始符号与轮序用于通信和 CSV，画面统一成车轮朝车头滚动为正。
            rpm[wheel] = FORWARD_SIGN[wheel] * telemetry[wheel + 4] / 10f;
            rpmText[wheel] = String.format(Locale.ROOT, "%.1f", Math.abs(rpm[wheel]));
            String direction = rpm[wheel] > 0 ? "向前" : rpm[wheel] < 0 ? "向后" : "静止";
            description.append(' ').append(WHEEL_NAMES[wheel]).append(direction)
                    .append(rpmText[wheel]).append(" RPM");
        }
        setContentDescription(description);
        invalidate();
    }

    void setSensorStatus(WheelTelemetry sample) {
        headingValid = sample.hasHeading && sample.headingValid;
        headingActive = sample.headingFeedbackActive;
        lateralActive = sample.hasEncoderLateral && sample.encoderLateralActive;
        wheelFaultMask = sample.wheelFaultMask;
        invalidate();
    }

    void clearSpeeds() {
        headingValid = false;
        headingActive = false;
        lateralActive = false;
        wheelFaultMask = -1;
        hasSpeeds = false;
        setContentDescription("暂无四轮转速");
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float scale = Math.min(getWidth() / 330f, getHeight() / 248f);
        if (scale <= 0) return;
        canvas.save();
        canvas.translate((getWidth() - 330f * scale) / 2f, (getHeight() - 248f * scale) / 2f + 16f * scale);
        canvas.scale(scale, scale);


        paint.setColor(0xffe5e9f9);
        canvas.drawRoundRect(123, 51, 207, 177, 19, 19, paint);
        paint.setColor(0xffd5def6);
        canvas.drawRoundRect(138, 65, 192, 162, 12, 12, paint);
        if (!connected || parked || motionDirection == 'S') {
            paint.setColor(BLUE);
            canvas.drawPath(nose, paint);
        }
        drawSpeed(canvas);
        drawStatusIcons(canvas);

        long now = SystemClock.uptimeMillis();
        float seconds = Math.min(50, now - lastFrameMs) / 1000f;
        lastFrameMs = now;
        boolean moving = false;
        for (int wheel = 0; wheel < rpm.length; wheel++) {
            float speed = hasSpeeds ? rpm[wheel] : 0;
            if (speed != 0) {
                rollerOffset[wheel] = (rollerOffset[wheel] - speed * 1.4f * seconds + 14f) % 14f;
                moving = true;
            }
            drawWheel(canvas, wheel, speed);
        }
        boolean showDirection = connected && !parked && motionDirection != 'S';
        if (showDirection) drawMotion(canvas, now);
        canvas.restore();
        if (moving || showDirection) postInvalidateOnAnimation();
    }

    private void drawSpeed(Canvas canvas) {
        paint.setTypeface(speedTypeface);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(DARK);
        boolean showPercent = connected && !parked;
        paint.setTextSize(showPercent && speedPercent >= 100 ? 31 : 42);
        paint.setFontFeatureSettings("tnum");
        String number = !connected ? "—" : parked ? "P" : Integer.toString(speedPercent);
        float width = paint.measureText(number);
        float x = 165 - (width + (showPercent ? 10 : 0)) / 2f;
        int baseline = 127;
        canvas.drawText(number, x, baseline, paint);
        paint.setFontFeatureSettings(null);
        if (showPercent) {
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(11);
            canvas.drawText("%", x + width + 2, baseline + 3, paint);
        }
    }

    private void drawStatusIcons(Canvas canvas) {
        if (!connected) return;
        boolean imuReady = hasSpeeds && headingValid;
        if (imuReady && headingActive) drawIcon(canvas, headingBadge, 149, 1);
        if (imuReady && lateralActive) drawIcon(canvas, lateralBadge, 181, 1);
        // The reverse arrow reaches y=201. Keep all bottom indicators below it.
        drawIcon(canvas, imuReady ? imuBadge : imuWarning, 109, 219);

        if (speedMode == DriveCommand.SpeedMode.LIMITED) {
            drawIcon(canvas, limitBadge, 153, 219);
            text(canvas, modeSetting + "%", 178, 222.5f, 10, GREEN, true);
        } else if (speedMode == DriveCommand.SpeedMode.FIXED) {
            drawIcon(canvas, fixedBadge, 207, 219);
            text(canvas, modeSetting + "%", 234, 222.5f, 10, GREEN, true);
        }
    }

    private void drawIcon(Canvas canvas, ControlIcon icon, int x, int y) {
        int size = icon.getIntrinsicWidth();
        int left = x - size / 2;
        int top = y - size / 2;
        icon.setBounds(left, top, left + size, top + size);
        icon.draw(canvas);
    }

    // 箭头位置固定，亮色在箭头轮廓内沿行驶方向移动。
    private void drawMotion(Canvas canvas, long now) {
        float phase = (now % 720) / 720f;
        if (motionDirection == 'Q' || motionDirection == 'E') {
            canvas.save();
            canvas.translate(165, 114);
            if (motionDirection == 'Q') canvas.scale(-1, 1);
            drawTurningArrow(canvas, -61, phase);
            drawTurningArrow(canvas, 119, phase);
            canvas.restore();
            return;
        }
        canvas.save();
        switch (motionDirection) {
            case 'F': canvas.translate(165, 33); canvas.rotate(-90); break;
            case 'R': canvas.translate(165, 186); canvas.rotate(90); break;
            case 'G': canvas.translate(250, 112); break;
            case 'L': canvas.translate(80, 112); canvas.rotate(180); break;
            default: canvas.restore(); return;
        }
        motionArrow.reset();
        motionArrow.moveTo(-14, -4);
        motionArrow.lineTo(2, -4);
        motionArrow.lineTo(2, -9);
        motionArrow.lineTo(15, 0);
        motionArrow.lineTo(2, 9);
        motionArrow.lineTo(2, 4);
        motionArrow.lineTo(-14, 4);
        motionArrow.close();
        paint.setColor(0xff5274b2);
        canvas.drawPath(motionArrow, paint);
        canvas.save();
        canvas.clipPath(motionArrow);
        float x = -23 + phase * 48;
        paint.setColor(0xffaac9ff);
        canvas.drawRect(x, -10, x + 8, 10, paint);
        canvas.restore();
        drawArrowOutline(canvas);
        canvas.restore();
    }

    private void drawTurningArrow(Canvas canvas, float start, float phase) {
        float radius = 81;
        float shoulder = start + 36;
        motionArrow.reset();
        motionArrow.arcTo(-radius - 4, -radius - 4, radius + 4, radius + 4, start, 36, true);
        arrowPoint(shoulder, radius + 9);
        arrowPoint(shoulder + 11, radius);
        arrowPoint(shoulder, radius - 9);
        motionArrow.arcTo(-radius + 4, -radius + 4, radius - 4, radius - 4, shoulder, -36, false);
        motionArrow.close();
        paint.setColor(0xff5274b2);
        canvas.drawPath(motionArrow, paint);
        canvas.save();
        canvas.clipPath(motionArrow);
        paint.setColor(0xffaac9ff);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(20);
        canvas.drawArc(-radius, -radius, radius, radius, start - 12 + phase * 66, 12, false, paint);
        canvas.restore();
        drawArrowOutline(canvas);
    }

    private void arrowPoint(float degrees, float radius) {
        double angle = Math.toRadians(degrees);
        motionArrow.lineTo(radius * (float) Math.cos(angle), radius * (float) Math.sin(angle));
    }

    private void drawArrowOutline(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(0xff344f86);
        canvas.drawPath(motionArrow, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawWheel(Canvas canvas, int wheel, float speed) {
        boolean left = wheel % 2 == 0;
        float top = wheel < 2 ? 53 : 133;
        float x = left ? 104 : 204;
        paint.setColor(0xff34394d);
        canvas.drawRoundRect(x, top, x + 22, top + 40, 6, 6, paint);
        canvas.save();
        canvas.clipRect(x + 3, top + 4, x + 19, top + 36);
        paint.setStrokeWidth(3);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(speed == 0 ? 0xff777f97 : 0xffaabded);
        float slant = FORWARD_SIGN[wheel] * 6f;
        for (int roller = -1; roller <= 3; roller++) {
            float y = top + roller * 14f + rollerOffset[wheel];
            canvas.drawLine(x + 3, y - slant, x + 19, y + slant, paint);
        }
        canvas.restore();

        // 转向箭头靠近轮子，整组 RPM 读数向外留出间距。
        float textX = left ? 41 : 289;
        String direction = speed > 0 ? "↑ " : speed < 0 ? "↓ " : "";
        text(canvas, WHEEL_NAMES[wheel], textX, top + 7, 12, DARK, false);
        String reading = hasSpeeds ? direction + rpmText[wheel] : "—";
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(19);
        float readingSize = 19 * Math.min(1f, 73f / paint.measureText(reading));
        text(canvas, reading, textX, top + 26, readingSize, speed == 0 ? DARK : BLUE, true);
        text(canvas, "RPM", textX, top + 40, 9, 0xff52586e, false);
        if (wheelFaultMask >= 0 && (wheelFaultMask & (1 << wheel)) != 0) {
            drawIcon(canvas, wheelWarning, left ? 141 : 189, (int) top + 20);
        }
    }

    private void text(Canvas canvas, String label, float x, float y, float size, int color, boolean bold) {
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        canvas.drawText(label, x, y, paint);
    }
}

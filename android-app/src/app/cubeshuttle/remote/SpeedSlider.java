package app.cubeshuttle.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

final class SpeedSlider extends View {
    interface Listener { void onSpeedChanged(int percent); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final Listener listener;
    private final float density;
    private int percent = 20;
    private int finger = -1;

    SpeedSlider(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        setFocusable(true);
        setPercent(percent);
    }

    void setPercent(int value) {
        percent = value;
        setContentDescription("定速速度 " + value + "%");
        invalidate();
    }

    private float halfHeight() {
        return Math.min(getHeight() / 2f - 7 * density, 117 * density);
    }

    @Override protected void onDraw(Canvas canvas) {
        float half = halfHeight();
        if (half <= 0) return;
        float centerY = getHeight() / 2f;
        float top = centerY - half, bottom = centerY + half;
        float left = 3 * density, right = getWidth() - left;
        float corner = Math.min((right - left) / 2, 22 * density);
        outline.reset();
        outline.addRoundRect(left, top, right, bottom, corner, corner, Path.Direction.CW);
        paint.setColor(0xffe2e7f1);
        canvas.drawPath(outline, paint);
        canvas.save();
        canvas.clipPath(outline);
        float level = bottom - (bottom - top) * percent / 100f;
        paint.setColor(0xfffafcff);
        canvas.drawRect(left, level, right, bottom, paint);
        canvas.translate(getWidth() / 2f - density * 16, bottom - density * 40);
        canvas.scale(density, density);
        ControlIcon.drawSpeedometer(canvas, paint, 0xff365e79);
        canvas.restore();
        paint.setColor(0xffd2dbe8);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        canvas.drawPath(outline, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Math.abs(event.getY() - getHeight() / 2f) > halfHeight()) return false;
                finger = event.getPointerId(0);
                select(event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(finger);
                if (index >= 0) select(event.getY(index));
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) != finger) return true;
                finger = -1;
                return true;
            case MotionEvent.ACTION_UP:
                if (finger >= 0) {
                    select(event.getY());
                    performClick();
                }
                // 松手保持设定值，摇杆的松手动作独立负责停车。
            case MotionEvent.ACTION_CANCEL:
                finger = -1;
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private void select(float y) {
        float bottom = getHeight() / 2f + halfHeight();
        int value = Math.max(1, Math.min(100, Math.round((bottom - y) * 50f / halfHeight())));
        if (value != percent) listener.onSpeedChanged(value);
    }
}

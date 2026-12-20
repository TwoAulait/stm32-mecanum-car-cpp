package app.cubeshuttle.remote;

import java.util.Locale;

final class DriveCommand {
    enum SpeedMode { NORMAL, LIMITED, FIXED }
    private static final float DEAD_ZONE = 0.16f;
    private static final float FIXED_STOP_RADIUS = 0.34f;
    private static final float FIXED_START_RADIUS = 0.43f;
    private static final float SIDE_START = 0.24f;
    private static final float SIDE_DOMINANCE = 1.35f;
    private enum Axis { NONE, FORWARD_BACK, LEFT_RIGHT }
    private Axis axis = Axis.NONE;
    private boolean fixedMoving;

    // 界面保持 1–100%，平移和旋转指令把最小有效档映射到固件的 3%。
    static String toWireCommand(String command) {
        if (command.length() != 4 || "FRGLQE".indexOf(command.charAt(0)) < 0) return command;
        int percent = Integer.parseInt(command.substring(1));
        if (percent == 0) return "S";
        int mapped = 3 + Math.round((percent - 1) * 97f / 99f);
        return String.format(Locale.ROOT, "%c%03d", command.charAt(0), mapped);
    }

    static boolean holdsAfterRelease(SpeedMode mode, boolean cancelled) {
        return mode == SpeedMode.FIXED && !cancelled;
    }

    void reset() {
        axis = Axis.NONE;
        fixedMoving = false;
    }

    // 定速的停车区更大，起步和停车使用不同半径，避免在边缘反复启停。
    String translation(float x, float y, SpeedMode mode, int setting) {
        float horizontal = Math.abs(x);
        float vertical = Math.abs(y);
        float fixedThreshold = fixedMoving ? FIXED_STOP_RADIUS : FIXED_START_RADIUS;
        boolean insideCenter = mode == SpeedMode.FIXED
                ? Math.hypot(x, y) <= fixedThreshold
                : Math.max(horizontal, vertical) <= DEAD_ZONE;
        if (insideCenter) {
            reset();
            return "S";
        }
        // 明确推向另一轴时直接换向，斜向交界处保留原方向防抖。
        if (horizontal >= SIDE_START && horizontal >= SIDE_DOMINANCE * vertical) {
            axis = Axis.LEFT_RIGHT;
        } else if (vertical > DEAD_ZONE
                && (axis == Axis.NONE || vertical >= SIDE_DOMINANCE * horizontal)) {
            axis = Axis.FORWARD_BACK;
        }
        if (axis == Axis.NONE) {
            fixedMoving = false;
            return "S";
        }

        boolean sideways = axis == Axis.LEFT_RIGHT;
        float travel = Math.min(1f, sideways ? horizontal : vertical);
        if (travel <= DEAD_ZONE) {
            reset();
            return "S";
        }
        fixedMoving = mode == SpeedMode.FIXED;
        int maximum = mode == SpeedMode.LIMITED ? setting : 100;
        int percent = mode == SpeedMode.FIXED ? setting
                : Math.max(1, Math.round((travel - DEAD_ZONE) * maximum / (1f - DEAD_ZONE)));
        char direction = sideways ? (x < 0 ? 'L' : 'G') : (y < 0 ? 'F' : 'R');
        return String.format(Locale.ROOT, "%c%03d", direction, percent);
    }
}

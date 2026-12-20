package app.cubeshuttle.remote;

final class WheelTelemetry {
    int wheelFaultMask = -1;
    boolean headingFeedbackActive;
    final int[] speeds;
    final long faults;
    final boolean hasHeading;
    final boolean headingValid;
    final int headingCentidegrees;
    final int gyroZCentidegreesPerSecond;
    final boolean hasEncoderLateral;
    final boolean encoderLateralActive;
    final int encoderLateralMm;
    final int lateralCorrectionMmPerSecond;

    private WheelTelemetry(int[] speeds, long faults, boolean hasHeading, boolean headingValid,
                           int headingCentidegrees, int gyroZCentidegreesPerSecond,
                           boolean hasEncoderLateral, boolean encoderLateralActive,
                           int encoderLateralMm, int lateralCorrectionMmPerSecond) {
        this.speeds = speeds;
        this.faults = faults;
        this.hasHeading = hasHeading;
        this.headingValid = headingValid;
        this.headingCentidegrees = headingCentidegrees;
        this.gyroZCentidegreesPerSecond = gyroZCentidegreesPerSecond;
        this.hasEncoderLateral = hasEncoderLateral;
        this.encoderLateralActive = encoderLateralActive;
        this.encoderLateralMm = encoderLateralMm;
        this.lateralCorrectionMmPerSecond = lateralCorrectionMmPerSecond;
    }

    static WheelTelemetry parse(String report) {
        String[] fields = report.split(",", -1);
        boolean hasEncoderLateral = fields.length == 20 || fields.length == 22;
        // 兼容只发轮速、只附加航向及旧试验版的帧，统一导出正式版的字段。
        if ((fields.length != 14 && fields.length != 17 && fields.length != 21 && !hasEncoderLateral)
                || !"@RPM".equals(fields[0])) return null;

        try {
            int[] speeds = new int[12];
            for (int i = 0; i < speeds.length; i++) speeds[i] = Integer.parseInt(fields[i + 1]);
            long faults = Long.parseLong(fields[13]);

            if (fields.length == 14) {
                return new WheelTelemetry(speeds, faults, false, false, 0, 0, false, false, 0, 0);
            }
            boolean headingValid = "1".equals(fields[14]);
            if (!headingValid && !"0".equals(fields[14])) return null;
            int heading = Integer.parseInt(fields[15]);
            int gyroZ = Integer.parseInt(fields[16]);
            if (!hasEncoderLateral) {
                return new WheelTelemetry(speeds, faults, true, headingValid, heading, gyroZ, false, false, 0, 0);
            }
            boolean encoderLateralActive = "1".equals(fields[17]);
            if (!encoderLateralActive && !"0".equals(fields[17])) return null;
            WheelTelemetry sample = new WheelTelemetry(speeds, faults, true, headingValid, heading, gyroZ, true,
                    encoderLateralActive, Integer.parseInt(fields[18]), Integer.parseInt(fields[19]));
            if (fields.length == 22) {
                if (!"0".equals(fields[20]) && !"1".equals(fields[20])) return null;
                sample.headingFeedbackActive = "1".equals(fields[20]);
                sample.wheelFaultMask = Integer.parseInt(fields[21]);
                if (sample.wheelFaultMask < 0 || sample.wheelFaultMask > 15) return null;
            }
            return sample;
        } catch (NumberFormatException error) {
            return null;
        }
    }
}

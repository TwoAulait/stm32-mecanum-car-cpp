package app.cubeshuttle.remote;

import java.util.ArrayDeque;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Stores the most recent BLE telemetry samples, including samples after a stop. */
final class DriveLog {
    private static final int MAX_SAMPLES = 9000;
    private static final String HEADER = "unix_ms,local_time,elapsed_ms,last_sent_command,"
            + "fl_target_rpm,fr_target_rpm,rl_target_rpm,rr_target_rpm,"
            + "fl_measured_rpm,fr_measured_rpm,rl_measured_rpm,rr_measured_rpm,"
            + "fl_pwm_pct_signed,fr_pwm_pct_signed,rl_pwm_pct_signed,rr_pwm_pct_signed,feedback_faults,"
            + "imu_heading_valid,imu_heading_deg,imu_gyro_z_raw_dps,"
            + "encoder_lateral_active,encoder_lateral_mm,lateral_correction_mm_per_s\r\n";
    private final ArrayDeque<String> samples = new ArrayDeque<>();
    private long startMs;

    void append(long wallMs, long monotonicMs, String command, WheelTelemetry sample) {
        int[] speeds = sample.speeds;
        if (samples.isEmpty()) startMs = monotonicMs;
        StringBuilder row = new StringBuilder(112);
        row.append(wallMs).append(',').append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS XXX", Locale.ROOT).format(new Date(wallMs))).append(',').append(monotonicMs - startMs).append(',').append(command);
        for (int i = 4; i < 8; i++) row.append(',').append(speeds[i] / 10.0);
        for (int i = 0; i < 4; i++) row.append(',').append(speeds[i] / 10.0);
        for (int i = 8; i < 12; i++) row.append(',').append(speeds[i]);
        row.append(',').append(sample.faults).append(',');
        if (sample.hasHeading) row.append(sample.headingValid ? 1 : 0);
        row.append(',');
        if (sample.headingValid) row.append(sample.headingCentidegrees / 100.0);
        row.append(',');
        if (sample.headingValid) row.append(sample.gyroZCentidegreesPerSecond / 100.0);
        row.append(',');
        if (sample.hasEncoderLateral) row.append(sample.encoderLateralActive ? 1 : 0);
        row.append(',');
        if (sample.encoderLateralActive) row.append(sample.encoderLateralMm);
        row.append(',');
        if (sample.encoderLateralActive) row.append(sample.lateralCorrectionMmPerSecond);
        row.append("\r\n");
        if (samples.size() == MAX_SAMPLES) samples.removeFirst();
        samples.addLast(row.toString());
    }

    void clear() {
        samples.clear();
    }

    boolean isEmpty() { return samples.isEmpty(); }

    String csv() {
        StringBuilder content = new StringBuilder(HEADER);
        for (String row : samples) content.append(row);
        return content.toString();
    }
}

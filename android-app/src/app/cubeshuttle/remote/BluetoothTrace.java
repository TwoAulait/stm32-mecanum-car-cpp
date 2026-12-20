package app.cubeshuttle.remote;

import android.os.SystemClock;
import android.util.Log;
import java.util.ArrayDeque;

final class BluetoothTrace {
    private final long startedAt = SystemClock.elapsedRealtime();
    private final ArrayDeque<String> events = new ArrayDeque<>();

    synchronized void add(String message) {
        String event = (SystemClock.elapsedRealtime() - startedAt) + " ms  " + message;
        Log.i("CarRemoteBT", event);
        if (events.size() == 100) events.removeFirst();
        events.addLast(event);
    }

    synchronized String report() {
        if (events.isEmpty()) return "还没有连接记录。";
        StringBuilder report = new StringBuilder();
        for (String event : events) report.append(event).append('\n');
        return report.toString();
    }
}

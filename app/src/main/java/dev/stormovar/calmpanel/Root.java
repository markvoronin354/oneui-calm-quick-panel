package dev.stormovar.calmpanel;

import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Runs shell commands with su (KernelSU / Magisk). Used for the Settings.Global copy and logcat. */
final class Root {

    static final class Result {
        final int code;
        final String out;

        Result(int code, String out) {
            this.code = code;
            this.out = out;
        }

        boolean ok() {
            return code == 0;
        }
    }

    static Result run(String cmd, long timeoutMs) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                try (InputStream in = p.getInputStream()) {
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0) {
                        synchronized (buf) {
                            if (buf.size() < 2_000_000) buf.write(b, 0, n);
                        }
                    }
                } catch (Exception ignored) {
                }
            });
            reader.start();
            if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                p.destroy();
                return new Result(-2, "timed out (root prompt not answered?)");
            }
            reader.join(1000);
            synchronized (buf) {
                return new Result(p.exitValue(), buf.toString("UTF-8"));
            }
        } catch (Exception e) {
            return new Result(-1, String.valueOf(e));
        }
    }

    /** Copies the settings into Settings.Global so System UI can read them without the provider. */
    static Result syncGlobal(SharedPreferences p) {
        StringBuilder cmd = new StringBuilder();
        for (String k : Bridge.KEYS) {
            cmd.append("settings put global ").append(Bridge.GLOBAL_PREFIX).append(k).append(' ')
                    .append(p.getBoolean(k, Bridge.def(k)) ? 1 : 0).append(" && ");
        }
        for (String k : Bridge.INT_KEYS) {
            cmd.append("settings put global ").append(Bridge.GLOBAL_PREFIX).append(k).append(' ')
                    .append(p.getInt(k, Bridge.defInt(k))).append(" && ");
        }
        cmd.append("echo synced");
        return run(cmd.toString(), 15000);
    }

    /** CalmPanel lines from logcat (System UI's hook writes there even when the provider is unreachable). */
    static Result logcat() {
        return run("logcat -d -v time | grep -i calmpanel | tail -n 2000", 15000);
    }
}

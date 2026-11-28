package local.lampanative;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The remote's microphone while its button is held: what is said, recorded on a thread of its own (Voice's WAV). */
final class Mic {
    private Mic() {}

    // null: not allowed, no microphone, or another app has it
    static AudioRecord open(Context c) {
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null;
        int min = AudioRecord.getMinBufferSize(Voice.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Voice.RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Voice.RATE * 2));
        if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
        r.release();
        return null;
    }

    // Until held says no, Voice.MAX_MS at most; level: each new one (Voice.level); said gets it all, after the microphone
    // is let go. Both on the recorder's thread.
    static void record(AudioRecord r, BooleanSupplier held, IntConsumer level, Consumer<byte[]> said) {
        new Thread(() -> {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[3200]; // 0.1 s at most a read
            long end = System.nanoTime() + Voice.MAX_MS * 1_000_000L;
            int shownLevel = -1;
            try { // the microphone let go and the next press possible whatever a read throws
                r.startRecording();
                // not waiting for a full piece: the remote stops streaming as the button is let go, and a read waiting
                // for one would never return (seen: stuck until the next press, which it then took too)
                while (held.getAsBoolean() && System.nanoTime() < end) {
                    int n = r.read(b, 0, b.length, AudioRecord.READ_NON_BLOCKING);
                    if (n < 0) break;
                    if (n == 0) {
                        SystemClock.sleep(20);
                        continue;
                    }
                    all.write(b, 0, n);
                    int now = Voice.level(b, n);
                    if (now != shownLevel) {
                        shownLevel = now;
                        level.accept(now);
                    }
                }
            } catch (RuntimeException e) {
                Log.w(Main.TAG, "voice: recording", e);
            } finally {
                r.release(); // stops it too
                said.accept(all.toByteArray());
            }
        }, "voice").start();
    }
}

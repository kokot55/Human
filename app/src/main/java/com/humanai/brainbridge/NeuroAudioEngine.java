package com.humanai.brainbridge;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;

public final class NeuroAudioEngine {
    // Configurable stereo audio experiment engine; see MainActivity for UI profiles.
    public interface Listener { void onStopped(String reason); }
    private static final int SAMPLE_RATE = 44100;
    private static final double MAX_GAIN = 0.08; // digital amplitude only; not an SPL guarantee
    private volatile boolean running = false;
    private AudioTrack track;
    private Thread worker;

    public synchronized boolean start(double leftHz, double rightHz, int durationMinutes, double pulseHz, Listener listener) {
        if (running || leftHz < 80 || leftHz > 1000 || rightHz < 80 || rightHz > 1000
                || Math.abs(rightHz-leftHz) < 1 || Math.abs(rightHz-leftHz) > 40
                || durationMinutes < 1 || durationMinutes > 30 || pulseHz < 0 || pulseHz > 4) return false;
        int min = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return false;
        int bufferBytes = Math.max(min, 4096);
        AudioTrack output;
        try {
            output = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(bufferBytes * 2).setTransferMode(AudioTrack.MODE_STREAM).build();
        } catch (Exception e) { return false; }
        if (output.getState() != AudioTrack.STATE_INITIALIZED) { output.release(); return false; }
        track = output;
        running = true;
        worker = new Thread(() -> render(output, leftHz, rightHz, durationMinutes, pulseHz, listener), "HUMAN-NeuroAudio");
        worker.start();
        return true;
    }

    private void render(AudioTrack output, double leftHz, double rightHz, int durationMinutes, double pulseHz, Listener listener) {
        final int frames = 1024;
        short[] pcm = new short[frames * 2];
        long started = SystemClock.elapsedRealtime();
        long duration = durationMinutes * 60L * 1000L;
        double phaseL = 0, phaseR = 0;
        double stepL = 2.0 * Math.PI * leftHz / SAMPLE_RATE;
        double stepR = 2.0 * Math.PI * rightHz / SAMPLE_RATE;
        String reason = "Uživatel zastavil experiment.";
        try {
            output.play();
            while (running && SystemClock.elapsedRealtime() - started < duration) {
                long blockElapsed = SystemClock.elapsedRealtime() - started;
                for (int i=0;i<frames;i++) {
                    long elapsed = blockElapsed + (i * 1000L / SAMPLE_RATE);
                    long remaining = duration - elapsed;
                    double fadeIn = Math.min(1.0, elapsed / 3000.0);
                    double fadeOut = Math.min(1.0, Math.max(0.0, remaining) / 3000.0);
                    double pulse = pulseHz <= 0 ? 1.0 : 0.60 + 0.40 * (0.5 + 0.5 * Math.sin(2.0 * Math.PI * pulseHz * elapsed / 1000.0));
                    double gain = MAX_GAIN * Math.min(fadeIn, fadeOut) * pulse;
                    pcm[i*2] = (short)(Math.sin(phaseL) * gain * Short.MAX_VALUE);
                    pcm[i*2+1] = (short)(Math.sin(phaseR) * gain * Short.MAX_VALUE);
                    phaseL += stepL; phaseR += stepR;
                    if (phaseL >= 2*Math.PI) phaseL -= 2*Math.PI;
                    if (phaseR >= 2*Math.PI) phaseR -= 2*Math.PI;
                }
                int written = output.write(pcm, 0, pcm.length);
                if (written < 0) { reason = "AudioTrack write error: " + written; break; }
            }
            if (running && SystemClock.elapsedRealtime() - started >= duration) reason = "Experiment dokončen po " + durationMinutes + " minutách.";
        } catch (Exception e) {
            reason = "Audio experiment selhal: " + e.getClass().getSimpleName();
        } finally {
            running = false;
            try { output.pause(); output.flush(); output.stop(); } catch (Exception ignored) {}
            output.release();
            synchronized (this) { if (track == output) track = null; }
            if (listener != null) listener.onStopped(reason);
        }
    }

    public synchronized void stop() { running = false; }
    public boolean isRunning() { return running; }
}

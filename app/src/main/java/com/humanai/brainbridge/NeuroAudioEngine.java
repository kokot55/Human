package com.humanai.brainbridge;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;

public final class NeuroAudioEngine {
    public interface Listener { void onStopped(String reason); }
    private static final int SAMPLE_RATE = 44100;
    private static final double LEFT_HZ = 200.0, RIGHT_HZ = 210.0;
    private static final double MAX_GAIN = 0.08; // conservative digital amplitude; not an SPL guarantee
    private volatile boolean running = false;
    private AudioTrack track;
    private Thread worker;

    public synchronized boolean startFiveMinutes(Listener listener) {
        if (running) return false;
        int min = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return false;
        int bufferBytes = Math.max(min, 4096);
        track = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(bufferBytes * 2)
            .setTransferMode(AudioTrack.MODE_STREAM).build();
        if (track.getState() != AudioTrack.STATE_INITIALIZED) { track.release(); track=null; return false; }
        running = true;
        worker = new Thread(() -> render(listener), "HUMAN-NeuroAudio");
        worker.start();
        return true;
    }

    private void render(Listener listener) {
        final int frames = 1024;
        short[] pcm = new short[frames * 2];
        long started = SystemClock.elapsedRealtime();
        long duration = 5L * 60L * 1000L;
        double phaseL = 0, phaseR = 0;
        double stepL = 2.0 * Math.PI * LEFT_HZ / SAMPLE_RATE;
        double stepR = 2.0 * Math.PI * RIGHT_HZ / SAMPLE_RATE;
        String reason = "Uživatel zastavil experiment.";
        try {
            track.play();
            while (running && SystemClock.elapsedRealtime() - started < duration) {
                for (int i=0;i<frames;i++) {
                    long elapsed = SystemClock.elapsedRealtime() - started;
                    long remaining = duration - elapsed;
                    double fadeIn = Math.min(1.0, elapsed / 3000.0);
                    double fadeOut = Math.min(1.0, Math.max(0.0, remaining) / 3000.0);
                    double gain = MAX_GAIN * Math.min(fadeIn, fadeOut);
                    pcm[i*2] = (short)(Math.sin(phaseL) * gain * Short.MAX_VALUE);
                    pcm[i*2+1] = (short)(Math.sin(phaseR) * gain * Short.MAX_VALUE);
                    phaseL += stepL; phaseR += stepR;
                    if (phaseL >= 2*Math.PI) phaseL -= 2*Math.PI;
                    if (phaseR >= 2*Math.PI) phaseR -= 2*Math.PI;
                }
                int written = track.write(pcm, 0, pcm.length);
                if (written < 0) { reason = "AudioTrack write error: " + written; break; }
            }
            if (running && SystemClock.elapsedRealtime() - started >= duration) reason = "Experiment dokončen po 5 minutách.";
        } catch (Exception e) {
            reason = "Audio experiment selhal: " + e.getClass().getSimpleName();
        } finally {
            running = false;
            try { if (track != null) { track.pause(); track.flush(); track.stop(); track.release(); } } catch (Exception ignored) {}
            track = null;
            if (listener != null) listener.onStopped(reason);
        }
    }

    public synchronized void stop() {
        running = false;
        if (track != null) { try { track.pause(); } catch (Exception ignored) {} }
    }
    public boolean isRunning() { return running; }
}

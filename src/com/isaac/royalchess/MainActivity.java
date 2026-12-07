package com.isaac.royalchess;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;

import java.util.Random;

public class MainActivity extends Activity {
    private ChessView view;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        view = new ChessView(this);
        setContentView(view);
    }

    @Override
    public void onBackPressed() {
        if (!view.ui.back()) super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        view.release();
        super.onDestroy();
    }

    private static final class ChessView extends View implements Ui.Host {
        final Ui ui;
        private final SharedPreferences prefs;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final AudioTrack[] sounds = new AudioTrack[4];
        private Engine searching;
        private float downX, downY;
        private final Rect visible = new Rect();
        private int lastTop = -1, lastBottom = -1;

        ChessView(Context context) {
            super(context);
            prefs = context.getSharedPreferences("chess", Context.MODE_PRIVATE);
            ui = new Ui(this, prefs.getString("state", ""));
            makeSounds();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            lastTop = -1;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            // Keep clear of the status and navigation bars when the window extends behind them.
            getWindowVisibleDisplayFrame(visible);
            int[] at = new int[2];
            getLocationOnScreen(at);
            int top = Math.max(0, visible.top - at[1]);
            int bottom = Math.max(0, at[1] + getHeight() - visible.bottom);
            if (top != lastTop || bottom != lastBottom) {
                lastTop = top;
                lastBottom = bottom;
                ui.layout(getWidth(), getHeight(), top, bottom);
            }
            if (ui.draw(canvas, SystemClock.uptimeMillis())) postInvalidateDelayed(16);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
            } else if (e.getAction() == MotionEvent.ACTION_UP) {
                float slop = getResources().getDisplayMetrics().density * 24;
                if (Math.hypot(e.getX() - downX, e.getY() - downY) < slop) {
                    ui.tap(e.getX(), e.getY(), SystemClock.uptimeMillis());
                }
            }
            return true;
        }

        @Override
        public void redraw() {
            invalidate();
        }

        @Override
        public void think(final Engine position, final int skill, final int ticket) {
            cancelThinking();
            searching = position;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    long start = SystemClock.uptimeMillis();
                    final int move = position.bestMove(skill);
                    // A short pause so quick replies still feel natural.
                    long wait = Math.max(0, 550 - (SystemClock.uptimeMillis() - start));
                    main.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            ui.onThought(move, ticket);
                        }
                    }, wait);
                }
            }).start();
        }

        @Override
        public void cancelThinking() {
            if (searching != null) searching.cancel();
            searching = null;
        }

        @Override
        public void save(String state) {
            prefs.edit().putString("state", state).apply();
        }

        // Wooden knocks and chimes are synthesised, so the app ships without audio files.
        private void makeSounds() {
            sounds[0] = tone(new float[]{420, 910}, 0.09f, 55, 0.5f);
            sounds[1] = tone(new float[]{240, 610}, 0.14f, 32, 0.9f);
            sounds[2] = tone(new float[]{880, 1320}, 0.28f, 11, 0f);
            sounds[3] = tone(new float[]{523, 659, 784}, 0.7f, 4.5f, 0f);
        }

        private AudioTrack tone(float[] freqs, float seconds, float decay, float noise) {
            try {
                int rate = 22050, n = (int) (rate * seconds);
                short[] data = new short[n];
                Random rnd = new Random(3);
                for (int i = 0; i < n; i++) {
                    double t = i / (double) rate, v = 0;
                    for (float f : freqs) v += Math.sin(2 * Math.PI * f * t);
                    v /= freqs.length;
                    v += noise * (rnd.nextDouble() * 2 - 1) * Math.exp(-t * 500);
                    v *= Math.exp(-t * decay) * Math.min(1, i / 40.0);
                    data[i] = (short) (Math.max(-1, Math.min(1, v)) * 22000);
                }
                AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC);
                track.write(data, 0, n);
                return track;
            } catch (RuntimeException e) {
                return null;
            }
        }

        @Override
        public void sound(int kind) {
            AudioTrack t = sounds[kind];
            if (!ui.soundOn() || t == null) return;
            try {
                t.stop();
                t.reloadStaticData();
                t.play();
            } catch (IllegalStateException ignored) {
                // Sound is optional.
            }
        }

        void release() {
            cancelThinking();
            main.removeCallbacksAndMessages(null);
            for (AudioTrack t : sounds) if (t != null) t.release();
        }
    }
}

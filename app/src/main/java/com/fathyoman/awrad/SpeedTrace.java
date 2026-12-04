package com.fathyoman.awrad;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;
import android.view.ViewTreeObserver;

/** Measurement only: logs create->resumed and create->first draw per screen under the tag SPEED. */
final class SpeedTrace {
    private SpeedTrace() {
    }

    static void install(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private final java.util.WeakHashMap<Activity, Long> t0 = new java.util.WeakHashMap<Activity, Long>();

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
                t0.put(a, System.nanoTime());
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityResumed(final Activity a) {
                final Long s0 = t0.get(a);
                if (s0 == null) {
                    return;
                }
                android.util.Log.i("SPEED", a.getClass().getSimpleName() + " created->resumed ms="
                        + (System.nanoTime() - s0) / 1000000);
                final View d = a.getWindow().getDecorView();
                d.getViewTreeObserver().addOnDrawListener(new ViewTreeObserver.OnDrawListener() {
                    boolean done;

                    @Override
                    public void onDraw() {
                        if (done) {
                            return;
                        }
                        done = true;
                        android.util.Log.i("SPEED", a.getClass().getSimpleName() + " created->firstdraw ms="
                                + (System.nanoTime() - s0) / 1000000);
                    }
                });
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
                t0.remove(a);
            }
        });
    }
}

package com.nicoburns.rustview;

import android.view.WindowInsets;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Base class of the views implemented in Rust, through the {@code android-view} crate.
 *
 * <p>Use {@link RustView} for the app's main view. Views with a different implementation extend this
 * class, and implement {@link #newViewPeer} with a native method of their own.
 */
public abstract class AbstractRustView extends SurfaceView
        implements SurfaceHolder.Callback, Choreographer.FrameCallback {
    private static final long NO_VIEW_PEER = 0L;

    volatile long mViewPeer;
    final InputMethodManager mInputMethodManager;

    /** Creates the Rust {@code ViewPeer} that implements this view, and returns its ID. */
    protected abstract long newViewPeer(Context context);

    public AbstractRustView(Context context) {
        super(context);
        mInputMethodManager =
                (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        mViewPeer = newViewPeer(context);
        getHolder().addCallback(this);
    }

    private native int[] onMeasureNative(long peer, int widthSpec, int heightSpec);

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (mViewPeer == NO_VIEW_PEER) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int[] result = onMeasureNative(mViewPeer, widthSpec, heightSpec);
        if (result != null) {
            setMeasuredDimension(result[0], result[1]);
        } else {
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private native void onLayoutNative(
            long peer, boolean changed, int left, int top, int right, int bottom);

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (mViewPeer == NO_VIEW_PEER) {
            super.onLayout(changed, left, top, right, bottom);
            return;
        }
        onLayoutNative(mViewPeer, changed, left, top, right, bottom);
        super.onLayout(changed, left, top, right, bottom);
    }

    private native void onSizeChangedNative(long peer, int w, int h, int oldw, int oldh);

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        if (mViewPeer == NO_VIEW_PEER) {
            super.onSizeChanged(w, h, oldw, oldh);
            return;
        }
        onSizeChangedNative(mViewPeer, w, h, oldw, oldh);
        super.onSizeChanged(w, h, oldw, oldh);
    }

    private native boolean onKeyDownNative(long peer, int keyCode, KeyEvent event);

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (mViewPeer == NO_VIEW_PEER) return super.onKeyDown(keyCode, event);
        return onKeyDownNative(mViewPeer, keyCode, event) || super.onKeyDown(keyCode, event);
    }

    private native boolean onKeyUpNative(long peer, int keyCode, KeyEvent event);

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (mViewPeer == NO_VIEW_PEER) return super.onKeyUp(keyCode, event);
        return onKeyUpNative(mViewPeer, keyCode, event) || super.onKeyUp(keyCode, event);
    }

    private native boolean onTrackballEventNative(long peer, MotionEvent event);

    @Override
    public boolean onTrackballEvent(MotionEvent event) {
        if (mViewPeer == NO_VIEW_PEER) return super.onTrackballEvent(event);
        return onTrackballEventNative(mViewPeer, event) || super.onTrackballEvent(event);
    }

    private native boolean onTouchEventNative(long peer, MotionEvent event);

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // View.onTouchEvent, which normally does this, is not called if the peer handles the event.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                && isFocusableInTouchMode()
                && !isFocused()) {
            requestFocus();
        }
        if (mViewPeer == NO_VIEW_PEER) return super.onTouchEvent(event);
        return onTouchEventNative(mViewPeer, event) || super.onTouchEvent(event);
    }

    private native boolean onGenericMotionEventNative(long peer, MotionEvent event);

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (mViewPeer == NO_VIEW_PEER) return super.onGenericMotionEvent(event);
        return onGenericMotionEventNative(mViewPeer, event) || super.onGenericMotionEvent(event);
    }

    private native boolean onHoverEventNative(long peer, MotionEvent event);

    @Override
    public boolean onHoverEvent(MotionEvent event) {
        if (mViewPeer == NO_VIEW_PEER) return super.onHoverEvent(event);
        return onHoverEventNative(mViewPeer, event) || super.onHoverEvent(event);
    }

    private native void onFocusChangedNative(
            long peer, boolean gainFocus, int direction, Rect previouslyFocusedRect);

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        if (mViewPeer == NO_VIEW_PEER) return;
        onFocusChangedNative(mViewPeer, gainFocus, direction, previouslyFocusedRect);
    }

    private native void onWindowFocusChangedNative(long peer, boolean hasWindowFocus);

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (mViewPeer == NO_VIEW_PEER) return;
        onWindowFocusChangedNative(mViewPeer, hasWindowFocus);
    }

    private native void onApplyWindowInsetsNative(long peer);

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (mViewPeer == NO_VIEW_PEER) return super.onApplyWindowInsets(insets);
        onApplyWindowInsetsNative(mViewPeer);
        return super.onApplyWindowInsets(insets);
    }

    // `types` is an `InsetsType` in Rust. Puts left, top, right and bottom in `edges`, or
    // returns false while the view is detached.
    static boolean windowInsets(View view, int types, int[] edges) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(view);
        if (insets == null) {
            return false;
        }
        Insets found = insets.getInsets(insetsTypes(types));
        edges[0] = found.left;
        edges[1] = found.top;
        edges[2] = found.right;
        edges[3] = found.bottom;
        return true;
    }

    static boolean windowInsetsVisible(View view, int types) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(view);
        return insets != null && insets.isVisible(insetsTypes(types));
    }

    // The values behind `WindowInsetsCompat.Type` are not public, so `InsetsType` has its own.
    private static int insetsTypes(int types) {
        int mask = 0;
        if ((types & 1) != 0) mask |= WindowInsetsCompat.Type.statusBars();
        if ((types & 1 << 1) != 0) mask |= WindowInsetsCompat.Type.navigationBars();
        if ((types & 1 << 2) != 0) mask |= WindowInsetsCompat.Type.captionBar();
        if ((types & 1 << 3) != 0) mask |= WindowInsetsCompat.Type.ime();
        if ((types & 1 << 4) != 0) mask |= WindowInsetsCompat.Type.systemGestures();
        if ((types & 1 << 5) != 0) mask |= WindowInsetsCompat.Type.mandatorySystemGestures();
        if ((types & 1 << 6) != 0) mask |= WindowInsetsCompat.Type.tappableElement();
        if ((types & 1 << 7) != 0) mask |= WindowInsetsCompat.Type.displayCutout();
        return mask;
    }

    private native void onAttachedToWindowNative(long peer);

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mViewPeer == NO_VIEW_PEER) {
            removeFrameCallback();
            removeDelayedCallbacks();
            removeWakeUpCallbacks();
            mViewPeer = newViewPeer(getContext());
        }
        if (mViewPeer == NO_VIEW_PEER) return;
        onAttachedToWindowNative(mViewPeer);
    }

    private native void onDetachedFromWindowNative(long peer);

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mViewPeer == NO_VIEW_PEER) return;
        long peer = mViewPeer;
        mViewPeer = NO_VIEW_PEER;
        onDetachedFromWindowNative(peer);
        removeFrameCallback();
        removeDelayedCallbacks();
        removeWakeUpCallbacks();
    }

    private native void onWindowVisibilityChangedNative(long peer, int visibility);

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (mViewPeer == NO_VIEW_PEER) return;
        onWindowVisibilityChangedNative(mViewPeer, visibility);
    }

    private native void surfaceCreatedNative(long peer, SurfaceHolder holder);

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        if (mViewPeer == NO_VIEW_PEER) return;
        surfaceCreatedNative(mViewPeer, holder);
    }

    private native void surfaceChangedNative(
            long peer, SurfaceHolder holder, int format, int width, int height);

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (mViewPeer == NO_VIEW_PEER) return;
        surfaceChangedNative(mViewPeer, holder, format, width, height);
    }

    private native void surfaceDestroyedNative(long peer, SurfaceHolder holder);

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (mViewPeer == NO_VIEW_PEER) return;
        surfaceDestroyedNative(mViewPeer, holder);
    }

    void postFrameCallback() {
        if (mViewPeer == NO_VIEW_PEER) return;
        Choreographer c = Choreographer.getInstance();
        c.removeFrameCallback(this);
        c.postFrameCallback(this);
    }

    void removeFrameCallback() {
        Choreographer.getInstance().removeFrameCallback(this);
    }

    private native void doFrameNative(long peer, long frameTimeNanos);

    @Override
    public void doFrame(long frameTimeNanos) {
        if (mViewPeer == NO_VIEW_PEER) return;
        doFrameNative(mViewPeer, frameTimeNanos);
    }

    private native void delayedCallbackNative(long peer);

    private final Runnable mDelayedCallback =
            new Runnable() {
                @Override
                public void run() {
                    if (mViewPeer == NO_VIEW_PEER) return;
                    delayedCallbackNative(mViewPeer);
                }
            };

    boolean postDelayed(long delayMillis) {
        if (mViewPeer == NO_VIEW_PEER) return false;
        return postDelayed(mDelayedCallback, delayMillis);
    }

    boolean removeDelayedCallbacks() {
        return removeCallbacks(mDelayedCallback);
    }

    private native void wakeUpNative(long peer);

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean mWakeUpPending = new AtomicBoolean(false);

    private final Runnable mWakeUpCallback =
            new Runnable() {
                @Override
                public void run() {
                    mWakeUpPending.set(false);
                    if (mViewPeer == NO_VIEW_PEER) return;
                    wakeUpNative(mViewPeer);
                }
            };

    /**
     * Schedules a call to the peer's wake-up callback on the UI thread. Unlike the other methods
     * of this class, this may be called from any thread. Multiple calls made before the callback
     * runs are coalesced.
     */
    void postWakeUp() {
        if (mViewPeer == NO_VIEW_PEER) return;
        if (mWakeUpPending.compareAndSet(false, true)) {
            mMainHandler.post(mWakeUpCallback);
        }
    }

    void removeWakeUpCallbacks() {
        mMainHandler.removeCallbacks(mWakeUpCallback);
        mWakeUpPending.set(false);
    }

    private native void onConfigurationChangedNative(long peer, Configuration newConfig);

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mViewPeer == NO_VIEW_PEER) return;
        onConfigurationChangedNative(mViewPeer, newConfig);
    }

    private native boolean hasAccessibilityNodeProviderNative(long peer);

    private native AccessibilityNodeInfo createAccessibilityNodeInfoNative(
            long peer, int virtualViewId);

    private native AccessibilityNodeInfo accessibilityFindFocusNative(long peer, int virtualViewId);

    private native boolean performAccessibilityActionNative(
            long peer, int virtualViewId, int action, Bundle arguments);

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        if (mViewPeer == NO_VIEW_PEER) return super.getAccessibilityNodeProvider();
        final long peer = mViewPeer;
        if (!hasAccessibilityNodeProviderNative(peer)) {
            return super.getAccessibilityNodeProvider();
        }
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) {
                return createAccessibilityNodeInfoNative(peer, virtualViewId);
            }

            @Override
            public AccessibilityNodeInfo findFocus(int focusType) {
                return accessibilityFindFocusNative(peer, focusType);
            }

            @Override
            public boolean performAction(int virtualViewId, int action, Bundle arguments) {
                return performAccessibilityActionNative(
                        peer, virtualViewId, action, arguments);
            }
        };
    }

    private native boolean onCreateInputConnectionNative(long peer, EditorInfo outAttrs);

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (mViewPeer == NO_VIEW_PEER) return null;
        long peer = mViewPeer;
        if (!onCreateInputConnectionNative(peer, outAttrs)) {
            return null;
        }
        return new RustInputConnection(this, peer);
    }

    native String getTextBeforeCursorNative(long peer, int n);

    native String getTextAfterCursorNative(long peer, int n);

    native String getSelectedTextNative(long peer);

    native int getCursorCapsModeNative(long peer, int reqModes);

    native boolean deleteSurroundingTextNative(long peer, int beforeLength, int afterLength);

    native boolean deleteSurroundingTextInCodePointsNative(
            long peer, int beforeLength, int afterLength);

    native boolean setComposingTextNative(long peer, String text, int newCursorPosition);

    native boolean setComposingRegionNative(long peer, int start, int end);

    native boolean finishComposingTextNative(long peer);

    native boolean commitTextNative(long peer, String text, int newCursorPosition);

    native boolean setSelectionNative(long peer, int start, int end);

    native boolean performEditorActionNative(long peer, int editorAction);

    native boolean performContextMenuActionNative(long peer, int id);

    native boolean beginBatchEditNative(long peer);

    native boolean endBatchEditNative(long peer);

    native boolean inputConnectionSendKeyEventNative(long peer, KeyEvent event);

    native boolean inputConnectionClearMetaKeyStatesNative(long peer, int states);

    native boolean inputConnectionReportFullscreenModeNative(long peer, boolean enabled);

    native boolean requestCursorUpdatesNative(long peer, int cursorUpdateMode);

    native void closeInputConnectionNative(long peer);
}

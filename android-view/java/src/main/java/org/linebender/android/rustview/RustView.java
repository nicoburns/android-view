package org.linebender.android.rustview;

import android.content.Context;

/**
 * The app's main view, implemented in Rust.
 *
 * <p>The app's native library must implement {@link #newViewPeer}, and must be loaded (with {@code
 * System.loadLibrary}) before the first instance is created. There is one implementation per app:
 * for views with a different one, extend {@link AbstractRustView}.
 */
public final class RustView extends AbstractRustView {
    public RustView(Context context) {
        super(context);
    }

    @Override
    protected native long newViewPeer(Context context);
}

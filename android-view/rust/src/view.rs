use jni::{
    Env, EnvUnowned, NativeMethod,
    descriptors::Desc,
    errors::Result,
    jni_str,
    objects::{JClass, JIntArray},
    refs::LoaderContext,
    sys::{jint, jlong},
};
use ndk::event::Keycode;
use send_wrapper::SendWrapper;
use std::{
    cell::RefCell,
    collections::BTreeMap,
    ffi::c_void,
    rc::Rc,
    sync::{
        Mutex,
        atomic::{AtomicI64, Ordering},
    },
};

pub use crate::bindings::android::view::View;
/// Any view implemented in Rust: the Java `RustView`, or another subclass of `AbstractRustView`.
pub use crate::bindings::rustview::AbstractRustView as RustView;
use crate::{
    Rect, accessibility::*, bindings::android::view::SurfaceView,
    bindings::rustview::AbstractRustViewAPI, callback_ctx::*, context::*, events::*, handle::*,
    ime::*, insets::*, surface::*, view_configuration::*,
};

impl<'local> RustView<'local> {
    /// This view as an Android [`View`], to call the methods it inherits.
    pub fn as_view(&self) -> &View<'local> {
        AsRef::<SurfaceView>::as_ref(self).as_ref()
    }

    /// Creates an owned handle to this view which can be stored, and used
    /// to wake the view up outside of [`ViewPeer`] callbacks and from other
    /// threads.
    pub fn handle(&self, env: &mut Env<'local>) -> ViewHandle {
        ViewHandle::new(env, self)
    }
}

impl<'local> AsRef<View<'local>> for RustView<'local> {
    fn as_ref(&self) -> &View<'local> {
        self.as_view()
    }
}

impl<'local> View<'local> {
    /// The insets that the given types cause together in the window this view is attached to:
    /// for each edge, the largest of theirs (`WindowInsetsCompat.getInsets`). `None` while the
    /// view is detached.
    ///
    /// Before API level 30, where the platform's insets have no types, `WindowInsetsCompat`
    /// works them out from what the platform does report.
    pub fn window_insets(&self, env: &mut Env<'local>, types: InsetsType) -> Option<Insets> {
        let edges = JIntArray::new(env, 4).unwrap();
        let attached = RustView::window_insets(env, self, types.bits() as jint, &edges).unwrap();
        if !attached {
            return None;
        }
        let mut result = [0; 4];
        edges.get_region(env, 0, &mut result).unwrap();
        let [left, top, right, bottom] = result;
        Some(Insets {
            left,
            top,
            right,
            bottom,
        })
    }

    /// Whether all of the given types are visible in the window this view is attached to
    /// (`WindowInsetsCompat.isVisible`). `false` while the view is detached.
    pub fn window_insets_visible(&self, env: &mut Env<'local>, types: InsetsType) -> bool {
        RustView::window_insets_visible(env, self, types.bits() as jint).unwrap()
    }

    /// The position of this view's top left corner in its window, in pixels. Like
    /// [`View::root_view_size`], this is only up to date from [`ViewPeer::on_layout`] onwards.
    pub fn location_in_window(&self, env: &mut Env<'local>) -> (jint, jint) {
        let location = JIntArray::new(env, 2).unwrap();
        self.get_location_in_window(env, &location).unwrap();
        let mut result = [0; 2];
        location.get_region(env, 0, &mut result).unwrap();
        (result[0], result[1])
    }

    /// The size in pixels of the root view of the window this view is attached to, which is
    /// what window insets are relative to.
    ///
    /// This is `(0, 0)` before the first layout, and the old size between a resize and the
    /// layout that follows it. It is up to date in [`ViewPeer::on_layout`].
    pub fn root_view_size(&self, env: &mut Env<'local>) -> (jint, jint) {
        let root = self.get_root_view(env).unwrap();
        (root.get_width(env).unwrap(), root.get_height(env).unwrap())
    }

    pub fn view_configuration(&self, env: &mut Env<'local>) -> ViewConfiguration {
        ViewConfiguration::new(self, env)
    }
}

#[allow(unused_variables)]
pub trait ViewPeer {
    fn on_measure(
        &mut self,
        ctx: &mut CallbackCtx,
        width_spec: jint,
        height_spec: jint,
    ) -> Option<(jint, jint)> {
        None
    }

    fn on_layout(
        &mut self,
        ctx: &mut CallbackCtx,
        changed: bool,
        left: jint,
        top: jint,
        right: jint,
        bottom: jint,
    ) {
    }

    fn on_size_changed(&mut self, ctx: &mut CallbackCtx, w: jint, h: jint, oldw: jint, oldh: jint) {
    }

    fn on_key_down<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        key_code: Keycode,
        event: &KeyEvent<'local>,
    ) -> bool {
        false
    }

    fn on_key_up<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        key_code: Keycode,
        event: &KeyEvent<'local>,
    ) -> bool {
        false
    }

    fn on_trackball_event<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        event: &MotionEvent<'local>,
    ) -> bool {
        false
    }

    fn on_touch_event<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        event: &MotionEvent<'local>,
    ) -> bool {
        false
    }

    fn on_generic_motion_event<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        event: &MotionEvent<'local>,
    ) -> bool {
        false
    }

    fn on_hover_event<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        event: &MotionEvent<'local>,
    ) -> bool {
        false
    }

    fn on_focus_changed<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        gain_focus: bool,
        direction: jint,
        previously_focused_rect: Option<&Rect<'local>>,
    ) {
    }

    fn on_window_focus_changed(&mut self, ctx: &mut CallbackCtx, has_window_focus: bool) {}

    /// The window's insets changed (`View.onApplyWindowInsets`), for example because the soft
    /// keyboard was shown or hidden. [`View::window_insets`] has the new values. The view does
    /// not consume them.
    ///
    /// This can be called before the layout that goes with the new insets, such as at launch or
    /// on rotation, when [`View::root_view_size`] and [`View::location_in_window`] are not up to
    /// date yet. To work out which part of the view the insets cover, do so both here and in
    /// [`ViewPeer::on_layout`].
    fn on_apply_window_insets(&mut self, ctx: &mut CallbackCtx) {}

    fn on_attached_to_window(&mut self, ctx: &mut CallbackCtx) {}

    fn on_detached_from_window(&mut self, ctx: &mut CallbackCtx) {}

    fn on_window_visibility_changed(&mut self, ctx: &mut CallbackCtx, visibility: jint) {}

    fn surface_created<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        holder: &SurfaceHolder<'local>,
    ) {
    }

    fn surface_changed<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        holder: &SurfaceHolder<'local>,
        format: jint,
        width: jint,
        height: jint,
    ) {
    }

    fn surface_destroyed<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        holder: &SurfaceHolder<'local>,
    ) {
    }

    fn do_frame(&mut self, ctx: &mut CallbackCtx, frame_time_nanos: jlong) {}

    fn delayed_callback(&mut self, ctx: &mut CallbackCtx) {}

    /// Called on the UI thread some time after [`RustView::post_wake_up`] or
    /// [`ViewHandle::wake_up`] was called.
    fn wake_up(&mut self, ctx: &mut CallbackCtx) {}

    fn on_configuration_changed<'local>(
        &mut self,
        ctx: &mut CallbackCtx<'_, 'local>,
        new_config: &Configuration<'local>,
    ) {
    }

    fn as_accessibility_node_provider(&mut self) -> Option<&mut dyn AccessibilityNodeProvider> {
        None
    }

    fn as_input_connection(&mut self) -> Option<&mut dyn InputConnection> {
        None
    }
}

/// Sentinel peer ID matching `AbstractRustView.NO_VIEW_PEER`.
pub(crate) const NO_VIEW_PEER: jlong = 0;

static NEXT_PEER_ID: AtomicI64 = AtomicI64::new(1);
pub(crate) static PEER_MAP: Mutex<BTreeMap<jlong, SendWrapper<Rc<RefCell<Box<dyn ViewPeer>>>>>> =
    Mutex::new(BTreeMap::new());

pub(crate) fn take_view_peer(id: jlong) -> Option<SendWrapper<Rc<RefCell<Box<dyn ViewPeer>>>>> {
    if id == NO_VIEW_PEER {
        return None;
    }
    PEER_MAP.lock().unwrap().remove(&id)
}

pub(crate) fn with_peer<'local, F, T: Default>(
    env: &mut Env<'local>,
    view: RustView<'local>,
    id: jlong,
    f: F,
) -> Result<T>
where
    F: FnOnce(&mut CallbackCtx<'_, 'local>, &mut dyn ViewPeer) -> T,
{
    if id == NO_VIEW_PEER {
        return Ok(T::default());
    }
    let map = PEER_MAP.lock().unwrap();
    let Some(peer) = map.get(&id) else {
        return Ok(T::default());
    };
    let peer = Rc::clone(&**peer);
    drop(map);
    let mut peer = peer.borrow_mut();
    let mut ctx = CallbackCtx::new(env, view);
    let result = f(&mut ctx, &mut **peer);
    drop(peer);
    ctx.finish();
    Ok(result)
}

pub fn register_view_peer(peer: impl 'static + ViewPeer) -> jlong {
    let id = NEXT_PEER_ID.fetch_add(1, Ordering::Relaxed);
    let mut map = PEER_MAP.lock().unwrap();
    map.insert(id, SendWrapper::new(Rc::new(RefCell::new(Box::new(peer)))));
    id
}

/// Registers the native methods of the `AbstractRustView` base class.
///
/// Only the first call in the process has an effect. [`register_view_class`] calls this, so
/// it is only needed when a class's `newViewPeer` is bound without `register_view_class`
/// (as an exported `Java_...` symbol, for example). It must run before any other native
/// method of the view is called, which the start of `newViewPeer` guarantees.
pub fn register_view_natives(env: &mut Env<'_>) {
    // Loading the binding registers the methods that `view_native.rs` implements.
    AbstractRustViewAPI::get(env, &LoaderContext::None).unwrap();
}

/// Implements `newViewPeer` for `class`, which is the Java `RustView`
/// (`com/nicoburns/rustview/RustView`) or another subclass of `AbstractRustView` that
/// declares `newViewPeer` as a native method.
///
/// The Java `RustView` is the app's main view, and has one implementation per app. It can also be
/// provided by a library, such as a windowing backend, as an exported
/// `Java_com_nicoburns_rustview_RustView_newViewPeer` symbol. Registering one here
/// replaces that. Other views need a subclass each.
pub fn register_view_class<'local, 'other_local>(
    env: &mut Env<'local>,
    class: impl Desc<'local, JClass<'other_local>>,
    new_peer: for<'a> extern "system" fn(EnvUnowned<'a>, RustView<'a>, Context<'a>) -> jlong,
) {
    register_view_natives(env);
    // SAFETY: the type of `new_peer` matches the signature of `newViewPeer`.
    unsafe {
        env.register_native_methods(
            class,
            &[NativeMethod::from_raw_parts(
                jni_str!("newViewPeer"),
                jni_str!("(Landroid/content/Context;)J"),
                new_peer as *mut c_void,
            )],
        )
    }
    .unwrap();
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::{
        Arc,
        atomic::{AtomicUsize, Ordering},
    };

    struct CountingPeer {
        drops: Arc<AtomicUsize>,
    }

    impl Drop for CountingPeer {
        fn drop(&mut self) {
            self.drops.fetch_add(1, Ordering::SeqCst);
        }
    }

    impl ViewPeer for CountingPeer {}

    #[test]
    fn register_view_peer_returns_nonzero_unique_ids() {
        let drops = Arc::new(AtomicUsize::new(0));
        let id1 = register_view_peer(CountingPeer {
            drops: Arc::clone(&drops),
        });
        let id2 = register_view_peer(CountingPeer {
            drops: Arc::clone(&drops),
        });

        assert_ne!(id1, NO_VIEW_PEER);
        assert_ne!(id2, NO_VIEW_PEER);
        assert_ne!(id1, id2);

        drop(take_view_peer(id1));
        drop(take_view_peer(id2));
        assert_eq!(drops.load(Ordering::SeqCst), 2);
    }

    #[test]
    fn take_view_peer_is_idempotent_and_drops_peer() {
        let drops = Arc::new(AtomicUsize::new(0));
        let id = register_view_peer(CountingPeer {
            drops: Arc::clone(&drops),
        });

        assert!(take_view_peer(NO_VIEW_PEER).is_none());
        let peer = take_view_peer(id);
        assert!(peer.is_some());
        assert_eq!(drops.load(Ordering::SeqCst), 0);
        drop(peer);
        assert_eq!(drops.load(Ordering::SeqCst), 1);

        // Second cleanup for the same ID must be a no-op rather than panicking.
        assert!(take_view_peer(id).is_none());
        assert_eq!(drops.load(Ordering::SeqCst), 1);
    }

    #[test]
    fn repeated_reattach_cycles_replace_peers_without_leaks() {
        let drops = Arc::new(AtomicUsize::new(0));
        let mut seen_ids = Vec::new();

        for cycle in 0..4 {
            let id = register_view_peer(CountingPeer {
                drops: Arc::clone(&drops),
            });
            assert_ne!(id, NO_VIEW_PEER);
            assert!(!seen_ids.contains(&id));
            seen_ids.push(id);

            // Detach removes and drops the peer.
            let peer = take_view_peer(id);
            assert!(peer.is_some());
            drop(peer);
            assert_eq!(drops.load(Ordering::SeqCst), cycle + 1);

            // Repeated detach for the same ID is idempotent.
            assert!(take_view_peer(id).is_none());
        }

        let map = PEER_MAP.lock().unwrap();
        for id in seen_ids {
            assert!(!map.contains_key(&id));
        }
    }
}

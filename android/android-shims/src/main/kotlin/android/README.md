These are the desktop versions of a few small Android APIs the shared UI uses (SharedPreferences,
Log, Build, SystemClock, Color.parseColor, LruCache, BackHandler). They exist only in the desktop
build, so the Android code keeps using the real ones unchanged. Anything larger goes through an
`expect`/`actual` in `com.iambishistha.omanote.platform` instead.

# Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.
# WhimSafe Release Hardening & ProGuard/R8 Rules
-keep class * extends androidx.room.RoomDatabase
-keep class com.whimsafe.app.data.local.** { *; }
-keep class net.zetetic.database.** { *; }
-keep class com.google.crypto.tink.proto.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.crypto.tink.**

# Strip debug/verbose/info logging in release builds to prevent financial data leakage to logcat
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

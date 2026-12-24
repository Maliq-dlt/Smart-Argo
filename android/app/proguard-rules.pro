# R8 rules for the release build. Classes below are created by reflection, which R8 cannot see.

# WorkManager opens its Room database through the generated WorkDatabase_Impl's no-argument constructor. Without this
# rule R8 removed it and the release app crashed at start (NoSuchMethodException, 2026-11-24).
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Credential Manager finds the Play services provider (Google sign-in) by reflection; the Android docs ask for this rule
# in release builds, otherwise sign-in fails with "no provider dependencies found".
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# Keep WebView JS bridge methods for optional Cloudflare Turnstile verification in release builds.
-keepclassmembers class id.smartagro.app.TurnstileBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# ML Kit (QR scanner) creates its registrars by reflection. Without their no-argument constructors the release app logged
# NoSuchMethodException at start and the scanner had nothing to run on (seen in v0.2.14, 2026-12-24).
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

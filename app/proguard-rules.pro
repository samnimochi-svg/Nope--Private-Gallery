# Add project specific ProGuard rules here.
# R8 uses proguard-android-optimize.txt together with this file for release builds.

# Keep line numbers for crash de-obfuscation via mapping.txt,
# while hiding original source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Remove verbose, debug, and info logs in release builds.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Remove Throwable.printStackTrace() output in release builds.
-assumenosideeffects class java.lang.Throwable {
    public void printStackTrace();
}

# Flatten repackaged obfuscated classes for stronger obfuscation.
-repackageclasses ''
-allowaccessmodification

# Keep BiometricPrompt and FragmentActivity compatibility safe.
-keepclassmembers class * extends androidx.fragment.app.FragmentActivity {
    public <init>();
}

# Keep readable stack traces in release crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Jetpack Compose and Material3 ship their own consumer ProGuard rules, so no
# extra keeps are needed for them. R8 removes the unused Material icons.

# Keep the app's enums intact (used for UI state; defensive).
-keepclassmembers enum com.wifianalyzer.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

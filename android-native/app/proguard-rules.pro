# Keep JNI class & all native methods
-keep class com.tinyasr.studio.TinyAsrEngine { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep data models & updater
-keep class com.tinyasr.studio.WordToken { *; }
-keep class com.tinyasr.studio.AppRelease { *; }
-keep class com.tinyasr.studio.ContextProfile { *; }
-keep class com.tinyasr.studio.DictionaryRule { *; }
-keep class com.tinyasr.studio.SegmentItem { *; }
-keep class com.tinyasr.studio.TranscriptStats { *; }
-keep class com.tinyasr.studio.RecordingService { *; }
-keep class com.tinyasr.studio.QuickRecordWidget { *; }
-keep class com.tinyasr.studio.QuickRecordWidgetSmall { *; }
-keep class com.tinyasr.studio.QuickRecordTileService { *; }
-keep class com.tinyasr.studio.PdfHelper { *; }
-keep class com.tinyasr.studio.BookmarkItem { *; }
-keep class com.tinyasr.studio.SmartFeatures { *; }
-keep class com.tinyasr.studio.SmartBenchmarkResult { *; }
-keep class com.tinyasr.studio.StudioPrefs { *; }
-keep class com.tinyasr.studio.DiagnosticsLogger { *; }
-keep class com.tinyasr.studio.ui.BatchItemUi { *; }

# Keep AndroidX FileProvider
-keep class androidx.core.content.FileProvider { *; }

# Suppress harmless warnings from optional Kotlin metadata
-dontwarn kotlin.coroutines.**

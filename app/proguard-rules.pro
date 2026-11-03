# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in C:\Users\5h10\AppData\Local\Android\sdk/tools/proguard/proguard-android.txt
# You can edit the include path and flags by editing android.proguardFiles in build.gradle.

# Settings persist enum constants by name() and read them back with valueOf(); keep every app enum intact
# (ThemePreset, ThemeModeOption, ResumeMode, SubtitlePosition, LibraryViewMode, LibrarySortMode, LibraryTab, SortDirection).
-keep enum com.player1.app.** { *; }

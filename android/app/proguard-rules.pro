# R8 rules for Screen2Sleep. The libraries (Room, WorkManager, Compose, kotlinx.serialization, Health Connect)
# bring their own rules; manifest components (activities, receivers, widgets) are kept by the build.

# Keep file names and line numbers so crash logs from release builds can be read with mapping.txt.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

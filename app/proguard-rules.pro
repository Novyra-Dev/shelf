# Shelf release rules. Every rule says why it exists.

# Readable stack traces: keep file names and line numbers.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# junrar (CBR) and commons-compress (CB7) mention optional libraries that are not bundled.
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.codec.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

package com.nuvio.app.features.downloads

import android.util.AtomicFile
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Android renames the new record over the previous one. Windows File.renameTo refuses that replacement. */
@Implements(AtomicFile::class)
class DownloadAtomicFileShadow {
    companion object {
        @JvmStatic
        @Implementation
        fun rename(from: File, to: File) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

/** Present host paths with Android separators to FileProvider's configured-root check. */
@Implements(FileProvider::class, isInAndroidSdk = false)
class DownloadFileProviderShadow {
    companion object {
        @JvmStatic
        @Implementation
        fun removeTrailingSlash(path: String): String = path.replace(File.separatorChar, '/').removeSuffix("/")
    }
}

package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class MediaPickerApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: Drawable?,
    val launchIntent: Intent,
    val isGalleryApp: Boolean
)

data class DefaultPickerPreference(
    val packageName: String? = null,
    val isSystemPhotoPicker: Boolean = false
) {
    val isSet: Boolean get() = isSystemPhotoPicker || !packageName.isNullOrBlank()
}

private val knownGalleryPackages = setOf(
    "com.sec.android.gallery3d",           // Samsung Galaxy Gallery
    "com.google.android.apps.photos",      // Google Photos
    "com.google.android.apps.photosgo",    // Gallery (Google)
    "com.android.gallery3d",               // AOSP Gallery
    "com.google.android.gallery3d",
    "org.fossify.gallery",                 // Fossify Gallery
    "com.simplemobiletools.gallery",       // Simple Gallery
    "com.simplemobiletools.gallery.pro",   // Simple Gallery Pro
    "deckers.thibault.aves",               // Aves Gallery
    "com.alensw.PicFolder",                // QuickPic
    "com.diune.pictures",                  // Piktures
    "com.fstop.photo",                     // F-Stop Gallery
    "com.horaapps.leafpic",                // LeafPic
    "com.sonyericsson.album",              // Sony Album
    "com.miui.gallery",                    // Xiaomi Gallery
    "com.coloros.gallery3d",               // OPPO Gallery
    "com.oneplus.gallery",                 // OnePlus Gallery
    "com.vivo.gallery",                    // vivo Gallery
    "com.realme.gallery",                  // realme Gallery
    "com.huawei.photos",                   // Huawei Gallery
    "com.asus.gallery",                    // ASUS Gallery
    "com.motorola.MotGallery2",            // Motorola Gallery
    "com.lge.gallery",                     // LG Gallery
    "com.htc.album",                       // HTC Album
    "jp.co.sharp.android.gallery",         // SHARP Gallery
    "com.nothing.gallery",                 // Nothing Gallery
    "com.amazon.clouddrive.photos",        // Amazon Photos
    "jp.co.fujitsu.mobile_phone.gallery"   // Arrows Gallery
)

private val galleryPositiveKeywords = listOf(
    "gallery", "ギャラリー", "갤러리",
    "photos", "フォト", "album", "アルバム", "앨범", "사진첩",
    "picture", "ピクチャ"
)

private val nonGalleryExclusionKeywords = listOf(
    "icon", "アイコン", "아이콘",
    "theme", "テーマ", "테마",
    "pack", "パック",
    "wallpaper", "壁紙", "배경",
    "sticker", "スタンプ", "stamp",
    "scanner", "スキャン", "scan",
    "証明", "idphoto", "id photo", "passport",
    "edit", "エディタ",
    "file", "ファイル", "myfiles", "マイファイル",
    "drive", "ドライブ", "docs", "ドキュメント", "pdf",
    "mail", "メール", "message",
    "メモ", "note",
    "cloud", "dropbox", "onedrive", "office",
    "launcher", "ランチャー",
    "camera", "カメラ"
)

internal fun isLikelyGalleryApp(
    packageName: String,
    label: String,
    supportsActionPick: Boolean
): Boolean {
    if (packageName in knownGalleryPackages) return true
    if (!supportsActionPick) return false

    val pkgLower = packageName.lowercase()
    val labelLower = label.lowercase()

    if (nonGalleryExclusionKeywords.any { it in pkgLower || it in labelLower }) {
        return false
    }
    return galleryPositiveKeywords.any { it in pkgLower || it in labelLower }
}

/**
 * Discovers installed media picker apps across ACTION_PICK and ACTION_GET_CONTENT,
 * deduplicated by package name. Only genuine gallery apps are flagged with
 * isGalleryApp = true; all other apps (file managers, icon packs, ID photo apps, etc.)
 * are grouped under the single "Other apps" tile.
 */
fun queryGalleryPickerApps(context: Context): List<MediaPickerApp> {
    val packageManager = context.packageManager
    val selfPackage = context.packageName
    val mimeTypes = arrayOf("image/*", "video/*")

    val imagePickQueries = listOf(
        Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
        Intent(Intent.ACTION_PICK).apply { type = "image/*" },
        Intent(Intent.ACTION_PICK).apply { type = "vnd.android.cursor.dir/image" }
    )
    val videoPickQueries = listOf(
        Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI),
        Intent(Intent.ACTION_PICK).apply { type = "video/*" },
        Intent(Intent.ACTION_PICK).apply { type = "vnd.android.cursor.dir/video" }
    )

    val imageGetContentQuery = Intent(Intent.ACTION_GET_CONTENT).apply {
        type = "image/*"
    }
    val videoGetContentQuery = Intent(Intent.ACTION_GET_CONTENT).apply {
        type = "video/*"
    }

    val appsByPackage = linkedMapOf<String, MediaPickerApp>()
    val actionPickPackages = mutableSetOf<String>()
    val videoPickPackages = mutableSetOf<String>()

    for (query in videoPickQueries) {
        for (info in queryActivitiesCompat(packageManager, query)) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == selfPackage || !activityInfo.exported) continue
            videoPickPackages.add(pkg)
        }
    }

    val videoGetContentActivities = mutableSetOf<Pair<String, String>>()
    val videoGetContentPackages = mutableSetOf<String>()
    for (info in queryActivitiesCompat(packageManager, videoGetContentQuery)) {
        val activityInfo = info.activityInfo ?: continue
        val pkg = activityInfo.packageName ?: continue
        val cls = activityInfo.name ?: continue
        if (pkg == selfPackage || !activityInfo.exported) continue
        videoGetContentActivities.add(pkg to cls)
        videoGetContentPackages.add(pkg)
    }

    // 1. Collect ACTION_PICK candidates first
    for (query in imagePickQueries) {
        val resolved = queryActivitiesCompat(packageManager, query)
        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            val cls = activityInfo.name ?: continue
            if (pkg == selfPackage || !activityInfo.exported) continue
            actionPickPackages.add(pkg)
            if (appsByPackage.containsKey(pkg)) continue

            val label = info.loadLabel(packageManager)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            val isGallery = isLikelyGalleryApp(pkg, label, supportsActionPick = true)
            val includeVideo = isGallery || pkg in videoPickPackages || pkg in knownGalleryPackages
            val launchIntent = buildActionPickIntent(
                pkg = pkg,
                cls = cls,
                fallbackQuery = query,
                includeVideo = includeVideo,
                mimeTypes = mimeTypes
            )
            appsByPackage[pkg] = MediaPickerApp(
                packageName = pkg,
                activityName = cls,
                label = label,
                icon = runCatching { info.loadIcon(packageManager) }.getOrNull(),
                launchIntent = launchIntent,
                isGalleryApp = isGallery
            )
        }
    }

    // 2. Collect ACTION_GET_CONTENT candidates.
    // Prefer activities that declare support for BOTH image/* and video/* so we never
    // accidentally target an image-only activity-alias.
    // For gallery apps that support ACTION_GET_CONTENT, upgrade launchIntent to
    // ACTION_GET_CONTENT with type = "*/*" and EXTRA_MIME_TYPES = ["image/*", "video/*"]
    // so both images and videos appear and multi-select works reliably.
    val imageGetContentResults = queryActivitiesCompat(packageManager, imageGetContentQuery)
        .filter { info ->
            val activityInfo = info.activityInfo
            activityInfo != null &&
                !activityInfo.packageName.isNullOrBlank() &&
                !activityInfo.name.isNullOrBlank() &&
                activityInfo.packageName != selfPackage &&
                activityInfo.exported
        }
        .sortedBy { info ->
            val key = info.activityInfo.packageName to info.activityInfo.name
            if (key in videoGetContentActivities) 0 else 1
        }

    val upgradedGalleryPackages = mutableSetOf<String>()
    val seenGetContentPackages = mutableSetOf<String>()

    for (info in imageGetContentResults) {
        val activityInfo = info.activityInfo
        val pkg = activityInfo.packageName
        val cls = activityInfo.name
        if (!seenGetContentPackages.add(pkg)) continue

        val label = info.loadLabel(packageManager)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val existing = appsByPackage[pkg]
        val isGallery = existing?.isGalleryApp ?: isLikelyGalleryApp(
            packageName = pkg,
            label = label,
            supportsActionPick = pkg in actionPickPackages
        )
        val includeVideo = isGallery || pkg in videoGetContentPackages || pkg in knownGalleryPackages
        val getContentLaunchIntent = buildGetContentIntent(
            pkg = pkg,
            cls = cls,
            includeVideo = includeVideo,
            mimeTypes = mimeTypes
        )

        if (existing != null) {
            if (existing.isGalleryApp &&
                existing.launchIntent.action == Intent.ACTION_PICK &&
                upgradedGalleryPackages.add(pkg)
            ) {
                appsByPackage[pkg] = existing.copy(
                    activityName = cls,
                    launchIntent = getContentLaunchIntent
                )
            }
            continue
        }

        appsByPackage[pkg] = MediaPickerApp(
            packageName = pkg,
            activityName = cls,
            label = label,
            icon = runCatching { info.loadIcon(packageManager) }.getOrNull(),
            launchIntent = getContentLaunchIntent,
            isGalleryApp = isGallery
        )
    }

    val priorityOrder = mapOf(
        "com.sec.android.gallery3d" to 0,
        "com.google.android.apps.photos" to 1,
        "com.google.android.apps.photosgo" to 2
    )
    return appsByPackage.values.sortedWith(
        compareBy<MediaPickerApp> { if (it.isGalleryApp) 0 else 1 }
            .thenBy { priorityOrder[it.packageName] ?: 3 }
            .thenBy { it.label.lowercase() }
    )
}

private fun buildActionPickIntent(
    pkg: String,
    cls: String,
    fallbackQuery: Intent,
    includeVideo: Boolean,
    mimeTypes: Array<String>
): Intent {
    return if (includeVideo) {
        Intent(Intent.ACTION_PICK).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setClassName(pkg, cls)
        }
    } else {
        Intent(fallbackQuery).apply {
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setClassName(pkg, cls)
        }
    }
}

private fun buildGetContentIntent(
    pkg: String,
    cls: String,
    includeVideo: Boolean,
    mimeTypes: Array<String>
): Intent {
    return Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        if (includeVideo) {
            // Android requires primary type "*/*" when filtering multiple types via EXTRA_MIME_TYPES;
            // setting "image/*" causes Samsung Gallery and Google Photos to hide videos.
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
        } else {
            type = "image/*"
        }
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setClassName(pkg, cls)
    }
}

/**
 * Extracts selected media URIs from a picker result Intent, supporting both
 * multi-selection (ClipData) and single-selection (data).
 */
fun extractUrisFromPickerResult(data: Intent?): List<Uri> {
    if (data == null) return emptyList()
    val uris = mutableListOf<Uri>()

    val clipData = data.clipData
    if (clipData != null) {
        for (i in 0 until clipData.itemCount) {
            clipData.getItemAt(i).uri?.let { uris.add(it) }
        }
    }

    if (uris.isEmpty()) {
        data.data?.let { uris.add(it) }
    }

    return uris.filter { it != Uri.EMPTY }.distinct()
}

private fun queryActivitiesCompat(
    packageManager: PackageManager,
    intent: Intent
) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    packageManager.queryIntentActivities(
        intent,
        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
    )
} else {
    @Suppress("DEPRECATION")
    packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
}

package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Nope!-Private Gallery", appName)
    val powerOffTitle = context.getString(R.string.power_off_unlock_title)
    assertEquals("Safe exit with power button", powerOffTitle)
    val powerOffDesc = context.getString(R.string.power_off_unlock_desc)
    assertTrue(powerOffDesc.isNotEmpty())
  }

  @Test
  @Config(qualifiers = "ja")
  fun `verify Japanese string localization`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val galleryTitle = context.getString(R.string.gallery_title)
    assertEquals("ギャラリー", galleryTitle)
    val unlockLabel = context.getString(R.string.unlock_button_label)
    assertEquals("ロック解除", unlockLabel)
  }

  @Test
  @Config(qualifiers = "ko")
  fun `verify Korean string localization`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val galleryTitle = context.getString(R.string.gallery_title)
    assertEquals("갤러리", galleryTitle)
    val unlockLabel = context.getString(R.string.unlock_button_label)
    assertEquals("잠금 해제", unlockLabel)
  }

  @Test
  @Config(sdk = [29])
  fun `verify prompt info construction succeeds on Android 10 API 29`() {
    @Suppress("DEPRECATION")
    val promptInfo = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
      .setTitle("Nope!-Private Gallery")
      .setSubtitle("Authentication required")
      .setDeviceCredentialAllowed(true)
      .build()
    assertEquals("Nope!-Private Gallery", promptInfo.title)
    assertEquals("Authentication required", promptInfo.subtitle)
  }

  @Test
  @Config(sdk = [36])
  fun `verify prompt info construction succeeds on Android 16 API 36`() {
    val authenticators = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
        androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
    val promptInfo = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
      .setTitle("Nope!-Private Gallery")
      .setSubtitle("Authentication required")
      .setAllowedAuthenticators(authenticators)
      .build()
    assertEquals("Nope!-Private Gallery", promptInfo.title)
    assertEquals("Authentication required", promptInfo.subtitle)
  }

  @Test
  fun `galleryMedia data model behaves correctly`() {
    val dummyUri = Uri.parse("file:///dummy/path/photo.jpg")
    val media = GalleryMedia(id = "test-1", uri = dummyUri, isVideo = false, isSelected = false)
    assertFalse(media.isSelected)

    val selected = media.copy(isSelected = true)
    assertTrue(selected.isSelected)
    assertEquals("test-1", selected.id)
    assertEquals(dummyUri, selected.uri)
  }

  @Test
  fun `queryGalleryPickerApps prioritizes ACTION_PICK gallery apps and deduplicates`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val shadowPm = org.robolectric.Shadows.shadowOf(context.packageManager)

    val galleryInfo = android.content.pm.ResolveInfo().apply {
      activityInfo = android.content.pm.ActivityInfo().apply {
        packageName = "com.sec.android.gallery3d"
        name = "com.sec.android.gallery3d.PickerActivity"
        exported = true
        nonLocalizedLabel = "Gallery"
      }
    }
    val filesInfo = android.content.pm.ResolveInfo().apply {
      activityInfo = android.content.pm.ActivityInfo().apply {
        packageName = "com.example.files"
        name = "com.example.files.FilesActivity"
        exported = true
        nonLocalizedLabel = "Files"
      }
    }
    val iconPackInfo = android.content.pm.ResolveInfo().apply {
      activityInfo = android.content.pm.ActivityInfo().apply {
        packageName = "com.example.iconpack"
        name = "com.example.iconpack.PickerActivity"
        exported = true
        nonLocalizedLabel = "Cool Icon Pack"
      }
    }

    shadowPm.addResolveInfoForIntent(
      android.content.Intent(
        android.content.Intent.ACTION_PICK,
        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
      ),
      galleryInfo
    )
    shadowPm.addResolveInfoForIntent(
      android.content.Intent(android.content.Intent.ACTION_PICK).apply { type = "image/*" },
      iconPackInfo
    )
    shadowPm.addResolveInfoForIntent(
      android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).apply { type = "image/*" },
      galleryInfo
    )
    shadowPm.addResolveInfoForIntent(
      android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).apply { type = "image/*" },
      filesInfo
    )

    val apps = queryGalleryPickerApps(context)
    assertEquals(3, apps.size)
    assertEquals("com.sec.android.gallery3d", apps[0].packageName)
    assertTrue(apps[0].isGalleryApp)
    // Gallery app should be upgraded to ACTION_GET_CONTENT with type="*/*" and image+video EXTRA_MIME_TYPES
    assertEquals(android.content.Intent.ACTION_GET_CONTENT, apps[0].launchIntent.action)
    assertEquals("*/*", apps[0].launchIntent.type)
    assertTrue(apps[0].launchIntent.hasCategory(android.content.Intent.CATEGORY_OPENABLE))
    assertEquals(
      listOf("image/*", "video/*"),
      apps[0].launchIntent.getStringArrayExtra(android.content.Intent.EXTRA_MIME_TYPES)?.toList()
    )
    assertTrue(apps[0].launchIntent.getBooleanExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, false))
    val others = apps.filter { !it.isGalleryApp }.map { it.packageName }.toSet()
    assertEquals(setOf("com.example.files", "com.example.iconpack"), others)
  }

  @Test
  fun `queryGalleryPickerApps prefers dual image-and-video activity and configures ACTION_PICK for video`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val shadowPm = org.robolectric.Shadows.shadowOf(context.packageManager)

    val imageOnlyComponent = android.content.ComponentName(
      "com.google.android.apps.photos",
      "com.google.android.apps.photos.ImageOnlyPicker"
    )
    val dualMediaComponent = android.content.ComponentName(
      "com.google.android.apps.photos",
      "com.google.android.apps.photos.ImageAndVideoPicker"
    )
    val pickOnlyComponent = android.content.ComponentName(
      "org.fossify.gallery",
      "org.fossify.gallery.PickerActivity"
    )

    shadowPm.addOrUpdateActivity(
      android.content.pm.ActivityInfo().apply {
        packageName = imageOnlyComponent.packageName
        name = imageOnlyComponent.className
        exported = true
        nonLocalizedLabel = "Photos"
      }
    )
    shadowPm.addIntentFilterForActivity(
      imageOnlyComponent,
      android.content.IntentFilter(android.content.Intent.ACTION_GET_CONTENT).apply {
        addCategory(android.content.Intent.CATEGORY_DEFAULT)
        addDataType("image/*")
      }
    )

    shadowPm.addOrUpdateActivity(
      android.content.pm.ActivityInfo().apply {
        packageName = dualMediaComponent.packageName
        name = dualMediaComponent.className
        exported = true
        nonLocalizedLabel = "Photos"
      }
    )
    shadowPm.addIntentFilterForActivity(
      dualMediaComponent,
      android.content.IntentFilter(android.content.Intent.ACTION_GET_CONTENT).apply {
        addCategory(android.content.Intent.CATEGORY_DEFAULT)
        addDataType("image/*")
        addDataType("video/*")
      }
    )

    shadowPm.addOrUpdateActivity(
      android.content.pm.ActivityInfo().apply {
        packageName = pickOnlyComponent.packageName
        name = pickOnlyComponent.className
        exported = true
        nonLocalizedLabel = "Fossify Gallery"
      }
    )
    shadowPm.addIntentFilterForActivity(
      pickOnlyComponent,
      android.content.IntentFilter(android.content.Intent.ACTION_PICK).apply {
        addCategory(android.content.Intent.CATEGORY_DEFAULT)
        addDataType("image/*")
      }
    )
    shadowPm.addIntentFilterForActivity(
      pickOnlyComponent,
      android.content.IntentFilter(android.content.Intent.ACTION_PICK).apply {
        addCategory(android.content.Intent.CATEGORY_DEFAULT)
        addDataType("video/*")
      }
    )

    val apps = queryGalleryPickerApps(context)
    val photos = apps.first { it.packageName == "com.google.android.apps.photos" }
    assertEquals("com.google.android.apps.photos.ImageAndVideoPicker", photos.activityName)
    assertEquals("*/*", photos.launchIntent.type)
    assertEquals(
      listOf("image/*", "video/*"),
      photos.launchIntent.getStringArrayExtra(android.content.Intent.EXTRA_MIME_TYPES)?.toList()
    )

    val fossify = apps.first { it.packageName == "org.fossify.gallery" }
    assertEquals(android.content.Intent.ACTION_PICK, fossify.launchIntent.action)
    assertEquals("*/*", fossify.launchIntent.type)
    assertEquals(null, fossify.launchIntent.data)
    assertEquals(
      listOf("image/*", "video/*"),
      fossify.launchIntent.getStringArrayExtra(android.content.Intent.EXTRA_MIME_TYPES)?.toList()
    )
  }

  @Test
  fun `isLikelyGalleryApp filters unrelated apps accurately`() {
    assertTrue(isLikelyGalleryApp("com.sec.android.gallery3d", "ギャラリー", supportsActionPick = false))
    assertTrue(isLikelyGalleryApp("com.google.android.apps.photos", "フォト", supportsActionPick = false))
    assertTrue(isLikelyGalleryApp("com.custom.viewer", "My Photo Gallery", supportsActionPick = true))
    assertFalse(isLikelyGalleryApp("com.custom.viewer", "My Photo Gallery", supportsActionPick = false))
    assertFalse(isLikelyGalleryApp("com.example.iconpack", "Icon Pack Gallery", supportsActionPick = true))
    assertFalse(isLikelyGalleryApp("jp.example.icons", "アイコンギャラリー", supportsActionPick = true))
    assertFalse(isLikelyGalleryApp("com.example.idphoto", "証明写真メーカー", supportsActionPick = true))
    assertFalse(isLikelyGalleryApp("com.example.files", "Files", supportsActionPick = true))
  }

  @Test
  fun `defaultPickerPreference reports isSet accurately`() {
    assertFalse(DefaultPickerPreference().isSet)
    assertFalse(DefaultPickerPreference(packageName = "").isSet)
    assertTrue(DefaultPickerPreference(packageName = "com.sec.android.gallery3d").isSet)
    assertTrue(DefaultPickerPreference(isSystemPhotoPicker = true).isSet)
  }

  @Test
  fun `extractUrisFromPickerResult handles single and multiple selections`() {
    val uri1 = Uri.parse("content://media/external/images/media/1")
    val uri2 = Uri.parse("content://media/external/images/media/2")

    // Single selection
    val singleIntent = android.content.Intent().apply { data = uri1 }
    assertEquals(listOf(uri1), extractUrisFromPickerResult(singleIntent))

    // Multi selection with duplicate
    val clipData = android.content.ClipData.newRawUri("media", uri1).apply {
      addItem(android.content.ClipData.Item(uri2))
      addItem(android.content.ClipData.Item(uri1))
    }
    val multiIntent = android.content.Intent().apply { this.clipData = clipData }
    assertEquals(listOf(uri1, uri2), extractUrisFromPickerResult(multiIntent))

    // Null intent
    assertEquals(emptyList<Uri>(), extractUrisFromPickerResult(null))
  }
}

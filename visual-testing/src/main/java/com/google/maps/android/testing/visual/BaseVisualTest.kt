/*
 * Copyright 2026 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.maps.android.testing.visual

import android.app.Instrumentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.maps.android.testing.golden.GoldenImageDiff
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.AssumptionViolatedException
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Base class for Android visual and screenshot tests utilizing Google's Gemini Vision API.
 *
 * Provides:
 * - Direct access to [UiDevice], [Instrumentation], and target [Context].
 * - Automatic API key resolution (Instrumentation arguments -> System property -> Environment -> BuildConfig).
 * - High-level screenshot capture and decoding.
 * - [waitForMapRendering] to ensure map surfaces and vectors finish rendering before capture.
 * - [verifyScreenshotWithGoldenFallback]: Hybrid visual testing combining high-speed local pixel
 *   matching with Gemini AI fallback and first-run golden baseline recording.
 */
abstract class BaseVisualTest {

  protected val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
  protected val uiDevice: UiDevice = UiDevice.getInstance(instrumentation)
  protected val context: Context = instrumentation.targetContext

  /**
   * Gemini client used by [verifyScreenshotWithGoldenFallback]. Override it to pin a model or to
   * supply a custom HTTP client.
   */
  protected open val helper: GeminiVisualTestHelper = GeminiVisualTestHelper()

  /**
   * When true, [verifyScreenshotWithGoldenFallback] skips the test (through JUnit's `Assume`)
   * instead of failing it if Gemini is still unavailable after every retry, for example when the
   * model keeps answering `503` under high demand (see [GeminiUnavailableException]). The test is
   * reported as skipped, not passed. Any other failure, such as Gemini rejecting the screenshot or
   * an invalid API key, still fails the test.
   *
   * Defaults to false, so an unavailable Gemini fails the test unless you opt in.
   */
  protected open val skipWhenGeminiUnavailable: Boolean = false

  /**
   * Resolves the Gemini API key from various configuration sources.
   *
   * Resolution hierarchy:
   * 1. Instrumentation runner arguments (`-e GEMINI_API_KEY <key>`).
   * 2. System property (`gemini.api.key` or `GEMINI_API_KEY`).
   * 3. Environment variable (`GEMINI_API_KEY`).
   * 4. Reflection check for `BuildConfig.GEMINI_API_KEY`.
   */
  protected val geminiApiKey: String? by lazy {
    val args = InstrumentationRegistry.getArguments()
    val argKey = args.getString("GEMINI_API_KEY")
    if (!argKey.isNullOrBlank() && argKey != "YOUR_GEMINI_API_KEY") {
      return@lazy argKey
    }

    val propKey = System.getProperty("gemini.api.key") ?: System.getProperty("GEMINI_API_KEY")
    if (!propKey.isNullOrBlank() && propKey != "YOUR_GEMINI_API_KEY") {
      return@lazy propKey
    }

    val envKey = System.getenv("GEMINI_API_KEY")
    if (!envKey.isNullOrBlank() && envKey != "YOUR_GEMINI_API_KEY") {
      return@lazy envKey
    }

    // Try reflection against app BuildConfig
    val buildConfigKey = try {
      val buildConfigClass = Class.forName("${context.packageName}.BuildConfig")
      val field = buildConfigClass.getField("GEMINI_API_KEY")
      field.get(null) as? String
    } catch (_: Exception) {
      null
    }

    if (!buildConfigKey.isNullOrBlank() && buildConfigKey != "YOUR_GEMINI_API_KEY") {
      return@lazy buildConfigKey
    }

    null
  }

  /**
   * Takes a screenshot via [UiDevice], writes it to [filename] in cache/files dir,
   * and decodes it into a [Bitmap].
   */
  protected fun captureScreenshot(filename: String = "screenshot_${System.currentTimeMillis()}.png"): Bitmap {
    val screenshotFile = File(context.cacheDir, filename)
    screenshotFile.parentFile?.mkdirs()

    val screenshotTaken = uiDevice.takeScreenshot(screenshotFile)
    assertTrue("Failed to capture device screenshot: $filename", screenshotTaken)

    val bitmap = BitmapFactory.decodeFile(screenshotFile.absolutePath)
    assertTrue("Failed to decode screenshot bitmap: $filename", bitmap != null)

    Log.i("BaseVisualTest", "Captured screenshot: ${screenshotFile.absolutePath} (${bitmap.width}x${bitmap.height})")
    return bitmap
  }

  /**
   * Waits for MapView rendering to settle before taking a screenshot.
   *
   * Briefly waits for a `"Google Map"` accessibility node to appear (falling back to the full
   * screen if no matching node is present) and then uses the remaining [timeoutSeconds] budget to
   * poll screenshots until map tiles/overlays have rendered and stabilized across consecutive
   * frames.
   */
  protected fun waitForMapRendering(timeoutSeconds: Long = 30) {
    if (timeoutSeconds <= 0L) return

    val totalTimeoutMillis = TimeUnit.SECONDS.toMillis(timeoutSeconds)
    val startMillis = SystemClock.elapsedRealtime()
    val deadlineMillis = startMillis + totalTimeoutMillis

    // Wait briefly for the Google Map accessibility node so we can scope readiness checks to the
    // map bounds, while reserving budget to fall back to full-screen settle checks if the map view
    // uses a custom or localized content description.
    val mapNodeDescription = "Google Map"
    val nodeWaitMillis = minOf(totalTimeoutMillis / 2, 3_000L)
    val mapNodeFound = uiDevice.wait(
      Until.hasObject(By.descContains(mapNodeDescription)),
      nodeWaitMillis,
    ) == true
    if (!mapNodeFound) {
      Log.w(
        "BaseVisualTest",
        "Accessibility node containing \"$mapNodeDescription\" was not found within " +
          "${nodeWaitMillis}ms; falling back to full-screen map rendering settle check.",
      )
    }

    val remainingMillis = (deadlineMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    if (remainingMillis == 0L) {
      Log.w(
        "BaseVisualTest",
        "Timed out after ${timeoutSeconds}s before map rendering settle check could run.",
      )
      return
    }

    val probeFile = File(context.cacheDir, "_map_readiness_probe.png")
    try {
      val settled = MapRenderingReadiness.waitUntilSettled(
        timeoutMillis = remainingMillis,
        nowMillis = { SystemClock.elapsedRealtime() },
        sleepMillis = { millis ->
          try {
            Thread.sleep(millis)
          } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException("Interrupted while waiting for map rendering", e)
          }
        },
        boundsProvider = { uiDevice.findObject(By.descContains(mapNodeDescription))?.visibleBounds },
        captureFrame = {
          probeFile.parentFile?.mkdirs()
          if (uiDevice.takeScreenshot(probeFile)) {
            BitmapFactory.decodeFile(probeFile.absolutePath)
          } else {
            null
          }
        },
      )
      val elapsedMillis = SystemClock.elapsedRealtime() - startMillis
      if (settled) {
        Log.i("BaseVisualTest", "Map rendering settled in ${elapsedMillis}ms.")
      } else {
        Log.w(
          "BaseVisualTest",
          "Map rendering did not settle within ${timeoutSeconds}s (${elapsedMillis}ms elapsed); proceeding with capture.",
        )
      }
    } finally {
      probeFile.delete()
    }
  }

  /**
   * Hybrid Visual Verification:
   * 1. Compares [screenshotBitmap] against an existing golden image on disk via [GoldenImageDiff].
   * 2. If pixels match within [tolerancePercent], the test passes immediately without an API call.
   * 3. If the golden image is missing or the pixel comparison fails, falls back to Gemini Vision
   *    with [prompt] for semantic validation.
   * 4. If no golden existed and Gemini approves ([passCondition] returns true), records the
   *    screenshot as the new golden so future runs execute instantly offline.
   *
   * A golden that exists but diverged is never overwritten, even when Gemini approves the new
   * screenshot. Otherwise a regression approved by Gemini once would become the baseline and later
   * runs would fast-pass against it. To accept an intentional visual change, replace the golden
   * file yourself.
   *
   * @param testName Unique name of the test (used for the golden file name, e.g. "sydney_markers").
   * @param screenshotBitmap The captured bitmap to verify.
   * @param prompt The natural language specification prompt for Gemini.
   * @param passCondition Predicate verifying the Gemini text response. The default passes only when
   *   the last `PASSED` or `FAILED` verdict in the response is `PASSED` and is not negated (for
   *   example "NOT PASSED" fails).
   * @param goldensDirectory The directory where golden files are stored.
   * @param tolerancePercent The allowed pixel mismatch percentage before falling back to Gemini (default: 0.5%).
   * @param updateGoldenOnPass If true, records the screenshot as the golden baseline when no
   *   baseline existed and Gemini approves it. Existing baselines are never overwritten.
   */
  // [START maps_visual_golden_fallback]
  suspend fun verifyScreenshotWithGoldenFallback(
    testName: String,
    screenshotBitmap: Bitmap,
    prompt: String,
    passCondition: (String) -> Boolean = { isPassedVerdict(it) },
    goldensDirectory: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "goldens"),
    tolerancePercent: Double = 0.5,
    updateGoldenOnPass: Boolean = true,
  ) {
    val goldenFile = File(goldensDirectory, "$testName.png")
    val goldenBitmap = loadGoldenBaseline(testName, goldenFile)

    if (goldenBitmap != null) {
      val diffResult = GoldenImageDiff.compare(
        expected = goldenBitmap,
        actual = screenshotBitmap,
        maxDiffPercentage = tolerancePercent / 100.0,
      )

      if (diffResult.matches) {
        val pct = diffResult.diffPercentage * 100.0
        Log.i("BaseVisualTest", "Screenshot matched golden baseline perfectly for '$testName' (diff: $pct%). Fast pass!")
        return
      }

      val pct = diffResult.diffPercentage * 100.0
      Log.w("BaseVisualTest", "Screenshot diverged from golden for '$testName' (diff: $pct%). Falling back to Gemini Vision.")
    } else {
      Log.i("BaseVisualTest", "No existing golden baseline found for '$testName'. Consulting Gemini Vision.")
    }

    // Fallback to Gemini
    val apiKey = geminiApiKey
    if (apiKey.isNullOrBlank()) {
      assumeTrue(
        "Skipping Gemini visual verification for '$testName': GEMINI_API_KEY was not found. " +
          "Provide GEMINI_API_KEY via secrets.properties, instrumentation arguments, or environment variable.",
        false,
      )
      return
    }

    val geminiResponse = try {
      helper.analyzeImage(screenshotBitmap, prompt, apiKey)
    } catch (e: GeminiUnavailableException) {
      if (!skipWhenGeminiUnavailable) throw e
      Log.w("BaseVisualTest", "Gemini is unavailable, skipping the visual verification for '$testName'", e)
      throw AssumptionViolatedException("Skipping Gemini visual verification for '$testName': Gemini is unavailable. ${e.message}", e)
    }
    Log.i("BaseVisualTest", "Gemini response for '$testName':\n$geminiResponse")

    assertTrue("Gemini returned a null response for '$testName'", geminiResponse != null)
    val passed = passCondition(geminiResponse!!)

    assertTrue(
      "Gemini visual verification failed for '$testName'.\nPrompt:\n$prompt\n\nGemini Response:\n$geminiResponse",
      passed,
    )

    if (goldenBitmap != null) {
      Log.w(
        "BaseVisualTest",
        "Gemini approved '$testName', but the screenshot differs from its golden baseline. The golden was " +
          "not updated. If the change is intended, replace the golden with the new screenshot.",
      )
    } else if (updateGoldenOnPass) {
      try {
        goldensDirectory.mkdirs()
        FileOutputStream(goldenFile).use { out ->
          screenshotBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        Log.w("BaseVisualTest", "Saved new golden baseline for '$testName' at: ${goldenFile.absolutePath}")
        Log.i(
          "BaseVisualTest",
          "To commit this golden image to your repository for fast zero-quota CI runs, run:\n" +
            "adb pull ${goldenFile.absolutePath} app/src/androidTest/assets/goldens/$testName.png",
        )
      } catch (e: Exception) {
        Log.e("BaseVisualTest", "Failed to save updated golden image for '$testName'", e)
      }
    }
  }
  // [END maps_visual_golden_fallback]

  /**
   * Resolves a golden baseline [Bitmap] for [testName] by checking:
   * 1. Device storage override at [goldenFile] (`goldensDirectory/$testName.png`)
   * 2. Bundled instrumentation test APK assets (`src/androidTest/assets/goldens/$testName.png`)
   * 3. Bundled target application assets (`src/main/assets/goldens/$testName.png`). Prefer
   *    `src/androidTest/assets`: files under `src/main/assets` ship inside the release APK.
   * 4. JVM classpath resources (`src/test/resources/goldens/$testName.png`)
   */
  protected open fun loadGoldenBaseline(testName: String, goldenFile: File): Bitmap? {
    if (goldenFile.exists()) {
      BitmapFactory.decodeFile(goldenFile.absolutePath)?.let { return it }
    }
    val assetPath = "goldens/$testName.png"
    for (assetContext in listOf(instrumentation.context, context)) {
      try {
        assetContext.assets.open(assetPath).use { stream ->
          BitmapFactory.decodeStream(stream)?.let { return it }
        }
      } catch (_: Exception) {
        // Asset not present in this context
      }
    }
    try {
      javaClass.classLoader?.getResourceAsStream(assetPath)?.use { stream ->
        BitmapFactory.decodeStream(stream)?.let { return it }
      }
    } catch (_: Exception) {
      // Resource not present on classpath
    }
    return null
  }

  /**
   * Blocking version of [verifyScreenshotWithGoldenFallback] for Java test runners.
   */
  fun verifyScreenshotWithGoldenFallbackBlocking(
    testName: String,
    screenshotBitmap: Bitmap,
    prompt: String,
    passCondition: (String) -> Boolean = { isPassedVerdict(it) },
    goldensDirectory: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "goldens"),
    tolerancePercent: Double = 0.5,
    updateGoldenOnPass: Boolean = true,
  ) = runBlocking {
    verifyScreenshotWithGoldenFallback(
      testName = testName,
      screenshotBitmap = screenshotBitmap,
      prompt = prompt,
      passCondition = passCondition,
      goldensDirectory = goldensDirectory,
      tolerancePercent = tolerancePercent,
      updateGoldenOnPass = updateGoldenOnPass,
    )
  }
}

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

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.AssumptionViolatedException
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoldenFallbackLogicTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  @Before
  fun setApiKey() {
    System.setProperty("gemini.api.key", "test-key")
  }

  @After
  fun clearApiKey() {
    System.clearProperty("gemini.api.key")
  }

  @Test
  fun fastPassWhenGoldenMatches() = runBlocking {
    val goldensDir = tempFolder.newFolder("goldens")
    val testName = "sydney_map_test"

    // Create baseline bitmap (100x100 solid blue)
    val baselineBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.BLUE)
    }

    // Save baseline to goldens directory
    val goldenFile = File(goldensDir, "$testName.png")
    FileOutputStream(goldenFile).use { out ->
      baselineBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }

    // Actual screenshot is identical
    val screenshotBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.BLUE)
    }

    // Subclass BaseVisualTest with dummy key to verify fast-pass does NOT invoke network
    val testHarness = object : BaseVisualTest() {
      var invokedGemini = false
    }

    testHarness.verifyScreenshotWithGoldenFallback(
      testName = testName,
      screenshotBitmap = screenshotBitmap,
      prompt = "Verify map is blue",
      goldensDirectory = goldensDir,
    )

    // Golden file still exists and matches
    assertThat(goldenFile.exists()).isTrue()
  }

  @Test
  fun fastPassWhenBundledAssetGoldenMatchesOnFreshEmulator() = runBlocking {
    val emptyDeviceGoldensDir = tempFolder.newFolder("empty_device_goldens")
    val bundledBaseline = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.GREEN)
    }
    val matchingScreenshot = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.GREEN)
    }

    val testHarness = object : BaseVisualTest() {
      override fun loadGoldenBaseline(testName: String, goldenFile: File): Bitmap? = super.loadGoldenBaseline(testName, goldenFile) ?: bundledBaseline
    }

    // Even though emptyDeviceGoldensDir has no file on disk, the bundled asset baseline fast-passes
    // without requiring a GEMINI_API_KEY or making a network request.
    testHarness.verifyScreenshotWithGoldenFallback(
      testName = "committed_asset_golden",
      screenshotBitmap = matchingScreenshot,
      prompt = "Verify map is green",
      goldensDirectory = emptyDeviceGoldensDir,
    )
  }

  @Test
  fun divergedGoldenIsNotOverwrittenWhenGeminiPasses() = runBlocking {
    val goldensDir = tempFolder.newFolder("goldens")
    val goldenFile = File(goldensDir, "diverged.png")
    writePng(solidBitmap(Color.BLUE), goldenFile)
    val goldenBytes = goldenFile.readBytes()

    geminiHarness(answer = "PASSED").verifyScreenshotWithGoldenFallback(
      testName = "diverged",
      screenshotBitmap = solidBitmap(Color.RED),
      prompt = "Verify the map",
      goldensDirectory = goldensDir,
    )

    assertThat(goldenFile.readBytes()).isEqualTo(goldenBytes)
  }

  @Test
  fun missingGoldenIsRecordedWhenGeminiPasses() = runBlocking {
    val goldensDir = tempFolder.newFolder("goldens")

    geminiHarness(answer = "PASSED").verifyScreenshotWithGoldenFallback(
      testName = "first_run",
      screenshotBitmap = solidBitmap(Color.RED),
      prompt = "Verify the map",
      goldensDirectory = goldensDir,
    )

    assertThat(File(goldensDir, "first_run.png").exists()).isTrue()
  }

  @Test
  fun negatedVerdictFailsVerification() {
    val goldensDir = tempFolder.newFolder("goldens")

    val error = assertThrows(AssertionError::class.java) {
      runBlocking {
        geminiHarness(answer = "NOT PASSED: the marker is missing").verifyScreenshotWithGoldenFallback(
          testName = "negated",
          screenshotBitmap = solidBitmap(Color.RED),
          prompt = "Verify the map",
          goldensDirectory = goldensDir,
        )
      }
    }

    assertThat(error).hasMessageThat().contains("Gemini visual verification failed")
    assertThat(File(goldensDir, "negated.png").exists()).isFalse()
  }

  @Test
  fun skipsWhenGeminiStaysUnavailableAndSkippingIsEnabled() {
    val goldensDir = tempFolder.newFolder("goldens")

    val error = assertThrows(AssumptionViolatedException::class.java) {
      runBlocking {
        skippingUnavailableGeminiHarness().verifyScreenshotWithGoldenFallback(
          testName = "unavailable_skip",
          screenshotBitmap = solidBitmap(Color.RED),
          prompt = "Verify the map",
          goldensDirectory = goldensDir,
        )
      }
    }

    assertThat(error).hasMessageThat().contains("Gemini is unavailable")
    assertThat(error).hasCauseThat().isInstanceOf(GeminiUnavailableException::class.java)
    assertThat(File(goldensDir, "unavailable_skip.png").exists()).isFalse()
  }

  @Test
  fun failsWhenGeminiStaysUnavailableByDefault() {
    val goldensDir = tempFolder.newFolder("goldens")

    assertThrows(GeminiUnavailableException::class.java) {
      runBlocking {
        unavailableGeminiHarness().verifyScreenshotWithGoldenFallback(
          testName = "unavailable_fail",
          screenshotBitmap = solidBitmap(Color.RED),
          prompt = "Verify the map",
          goldensDirectory = goldensDir,
        )
      }
    }
  }

  @Test
  fun stillFailsOnRejectedScreenshotWhenSkippingIsEnabled() {
    val goldensDir = tempFolder.newFolder("goldens")
    val harness = object : BaseVisualTest() {
      override val skipWhenGeminiUnavailable = true
      override val helper = GeminiVisualTestHelper(
        preferredModel = "test-model",
        client = mockGeminiClient { generateContentResponse("FAILED: the map is blank") },
      )
    }

    val error = assertThrows(AssertionError::class.java) {
      runBlocking {
        harness.verifyScreenshotWithGoldenFallback(
          testName = "rejected_with_skip",
          screenshotBitmap = solidBitmap(Color.RED),
          prompt = "Verify the map",
          goldensDirectory = goldensDir,
        )
      }
    }

    assertThat(error).hasMessageThat().contains("Gemini visual verification failed")
  }

  /** Leaves [BaseVisualTest.skipWhenGeminiUnavailable] at its default, so tests cover the default. */
  private fun unavailableGeminiHarness() = object : BaseVisualTest() {
    override val helper = unavailableGeminiHelper()
  }

  private fun skippingUnavailableGeminiHarness() = object : BaseVisualTest() {
    override val skipWhenGeminiUnavailable = true
    override val helper = unavailableGeminiHelper()
  }

  private fun unavailableGeminiHelper() = GeminiVisualTestHelper(
    preferredModel = "test-model",
    client = mockGeminiClient(status = HttpStatusCode.ServiceUnavailable) { """{ "error": { "code": 503 } }""" },
  ).apply { retryBaseDelayMillis = 0L }

  private fun geminiHarness(answer: String) = object : BaseVisualTest() {
    override val helper = GeminiVisualTestHelper(
      preferredModel = "test-model",
      client = mockGeminiClient { generateContentResponse(answer) },
    )
  }

  private fun solidBitmap(color: Int): Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
    eraseColor(color)
  }

  private fun writePng(bitmap: Bitmap, file: File) {
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
  }
}

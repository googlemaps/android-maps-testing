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
import com.google.common.truth.Truth.assertThat
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeminiRetryTest {

  private val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

  @Before
  @After
  fun cleanup() {
    System.clearProperty("gemini.model")
    GeminiVisualTestHelper.resetSessionModel()
  }

  @Test
  fun retriesAfterRequestTimeout() = runBlocking {
    val client = scriptedClient(Outcome.Timeout, Outcome.Respond(HttpStatusCode.OK))

    val result = helper(client).analyzeImage(bitmap, "Verify the map", "key")

    assertThat(result).isEqualTo("PASSED")
    assertThat(client.calls).isEqualTo(2)
  }

  @Test
  fun retriesTransientServerErrors() = runBlocking {
    val client = scriptedClient(
      Outcome.Respond(HttpStatusCode.ServiceUnavailable),
      Outcome.Respond(HttpStatusCode.InternalServerError),
      Outcome.Respond(HttpStatusCode.OK),
    )

    val result = helper(client).analyzeImage(bitmap, "Verify the map", "key")

    assertThat(result).isEqualTo("PASSED")
    assertThat(client.calls).isEqualTo(3)
  }

  @Test
  fun retriesTooManyRequests() = runBlocking {
    val client = scriptedClient(Outcome.Respond(HttpStatusCode.TooManyRequests), Outcome.Respond(HttpStatusCode.OK))

    val result = helper(client).analyzeImage(bitmap, "Verify the map", "key")

    assertThat(result).isEqualTo("PASSED")
    assertThat(client.calls).isEqualTo(2)
  }

  @Test
  fun rethrowsTimeoutWhenEveryAttemptTimesOut() {
    val client = scriptedClient(Outcome.Timeout, Outcome.Timeout, Outcome.Timeout)

    val error = assertThrows(GeminiUnavailableException::class.java) {
      runBlocking { helper(client).analyzeImage(bitmap, "Verify the map", "key") }
    }
    assertThat(error).hasCauseThat().isInstanceOf(HttpRequestTimeoutException::class.java)
    assertThat(client.calls).isEqualTo(GeminiVisualTestHelper.MAX_ATTEMPTS)
  }

  @Test
  fun failsWithLastStatusWhenEveryAttemptIsTransient() {
    val client = scriptedClient(
      Outcome.Respond(HttpStatusCode.ServiceUnavailable),
      Outcome.Respond(HttpStatusCode.ServiceUnavailable),
      Outcome.Respond(HttpStatusCode.ServiceUnavailable),
    )

    val error = assertThrows(GeminiUnavailableException::class.java) {
      runBlocking { helper(client).analyzeImage(bitmap, "Verify the map", "key") }
    }
    assertThat(error).hasMessageThat().contains("503")
    assertThat(client.calls).isEqualTo(GeminiVisualTestHelper.MAX_ATTEMPTS)
  }

  @Test
  fun doesNotRetryClientErrors() {
    val client = scriptedClient(Outcome.Respond(HttpStatusCode.BadRequest), Outcome.Respond(HttpStatusCode.OK))

    val error = assertThrows(IllegalStateException::class.java) {
      runBlocking { helper(client).analyzeImage(bitmap, "Verify the map", "key") }
    }
    assertThat(error).hasMessageThat().contains("400")
    assertThat(error).isNotInstanceOf(GeminiUnavailableException::class.java)
    assertThat(client.calls).isEqualTo(1)
  }

  @Test
  fun defaultClientAllowsTwoMinutesPerRequest() {
    assertThat(GeminiVisualTestHelper.DEFAULT_REQUEST_TIMEOUT_MILLIS).isEqualTo(120_000L)
  }

  private fun helper(client: ScriptedClient) = GeminiVisualTestHelper(preferredModel = "gemini-test-flash", client = client.httpClient).apply {
    retryBaseDelayMillis = 0L
  }

  private sealed interface Outcome {
    data object Timeout : Outcome
    data class Respond(val status: HttpStatusCode) : Outcome
  }

  private class ScriptedClient(outcomes: List<Outcome>) {
    var calls = 0
      private set

    val httpClient = HttpClient(
      MockEngine { request ->
        val outcome = outcomes[calls++]
        when (outcome) {
          Outcome.Timeout -> throw HttpRequestTimeoutException(request.url.toString(), 120_000L)

          is Outcome.Respond -> {
            val body = if (outcome.status == HttpStatusCode.OK) generateContentResponse("PASSED") else """{ "error": { "code": ${outcome.status.value} } }"""
            respond(body, outcome.status, headersOf(HttpHeaders.ContentType, "application/json"))
          }
        }
      },
    )
  }

  private fun scriptedClient(vararg outcomes: Outcome) = ScriptedClient(outcomes.toList())
}

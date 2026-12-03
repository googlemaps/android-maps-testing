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

/**
 * Thrown by [GeminiVisualTestHelper] when Gemini is still unavailable after every retry: the
 * request timed out or failed with a network error, or the API kept answering
 * `429 Too Many Requests` or a `5xx` status, such as `503` when the model is under high demand.
 *
 * It says nothing about the screenshot under test, so [BaseVisualTest] can skip the test instead
 * of failing it, see [BaseVisualTest.skipWhenGeminiUnavailable]. It extends
 * [IllegalStateException], so code that catches that keeps working.
 */
class GeminiUnavailableException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

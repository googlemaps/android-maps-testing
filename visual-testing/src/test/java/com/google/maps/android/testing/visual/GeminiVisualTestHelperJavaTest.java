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

package com.google.maps.android.testing.visual;

import static com.google.common.truth.Truth.assertThat;

import java.lang.reflect.Constructor;
import org.junit.Test;

public class GeminiVisualTestHelperJavaTest {

  @Test
  public void defaultConstructorIsAccessibleFromJava() {
    GeminiVisualTestHelper helper = new GeminiVisualTestHelper();
    assertThat(helper).isNotNull();
  }

  @Test
  public void preferredModelConstructorIsAccessibleFromJava() {
    GeminiVisualTestHelper helper =
        new GeminiVisualTestHelper(GeminiVisualTestHelper.DEFAULT_FALLBACK_MODEL);
    assertThat(helper).isNotNull();
  }

  @Test
  public void syntheticDefaultConstructorPreservesClientDefaultForBinaryCompat() throws Exception {
    Class<?> httpClientClass = Class.forName("io.ktor.client.HttpClient");
    Class<?> markerClass = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker");
    Constructor<GeminiVisualTestHelper> syntheticCtor =
        GeminiVisualTestHelper.class.getConstructor(
            String.class, httpClientClass, int.class, markerClass);

    // Simulates a caller compiled against 1.0.0 invoking the $default constructor.
    GeminiVisualTestHelper withModel =
        syntheticCtor.newInstance(GeminiVisualTestHelper.DEFAULT_FALLBACK_MODEL, null, 2, null);
    assertThat(withModel).isNotNull();

    // Simulates a caller compiled against 1.0.0 calling GeminiVisualTestHelper()
    GeminiVisualTestHelper withDefaults = syntheticCtor.newInstance(null, null, 3, null);
    assertThat(withDefaults).isNotNull();
  }
}

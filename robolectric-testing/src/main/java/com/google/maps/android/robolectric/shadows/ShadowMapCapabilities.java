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

package com.google.maps.android.robolectric.shadows;

import com.google.android.gms.maps.model.MapCapabilities;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

/**
 * Robolectric shadow for {@link MapCapabilities}.
 *
 * <p>Reports feature availability (such as {@link #isAdvancedMarkersAvailable()} and {@link
 * #isDataDrivenStylingAvailable()}) in headless unit tests. Advanced markers are enabled by default
 * and can be toggled to test fallback paths.
 */
@Implements(MapCapabilities.class)
public class ShadowMapCapabilities {

  private boolean advancedMarkersAvailable = true;
  private boolean dataDrivenStylingAvailable;

  @Implementation
  protected boolean isAdvancedMarkersAvailable() {
    return advancedMarkersAvailable;
  }

  /** Sets whether {@link MapCapabilities#isAdvancedMarkersAvailable()} returns {@code true}. */
  public void setAdvancedMarkersAvailable(boolean available) {
    this.advancedMarkersAvailable = available;
  }

  @Implementation
  protected boolean isDataDrivenStylingAvailable() {
    return dataDrivenStylingAvailable;
  }

  /** Sets whether {@link MapCapabilities#isDataDrivenStylingAvailable()} returns {@code true}. */
  public void setDataDrivenStylingAvailable(boolean available) {
    this.dataDrivenStylingAvailable = available;
  }
}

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

import com.google.android.gms.maps.model.MarkerOptions;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/**
 * Robolectric shadow for {@link MarkerOptions}.
 *
 * <p>Captures properties that have no public getter on {@link MarkerOptions} (such as {@link
 * MarkerOptions#contentDescription(String)}) while forwarding to the real implementation so {@link
 * ShadowGoogleMap#addMarker(MarkerOptions)} can transfer them to the created marker without
 * reflective field lookups.
 */
@Implements(MarkerOptions.class)
public class ShadowMarkerOptions {

  @RealObject private MarkerOptions realMarkerOptions;
  private String contentDescription;

  @Implementation
  protected MarkerOptions contentDescription(String contentDescription) {
    this.contentDescription = contentDescription;
    return Shadow.directlyOn(
        realMarkerOptions,
        MarkerOptions.class,
        "contentDescription",
        ClassParameter.from(String.class, contentDescription));
  }

  /**
   * Returns the accessibility content description configured via {@link
   * MarkerOptions#contentDescription(String)}, or {@code null} if unset.
   */
  public String getContentDescription() {
    return contentDescription;
  }
}

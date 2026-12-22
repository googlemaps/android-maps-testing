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

import android.view.View;
import com.google.android.gms.maps.model.AdvancedMarker;
import com.google.android.gms.maps.model.AdvancedMarkerOptions;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;

/**
 * Robolectric shadow for {@link AdvancedMarker}.
 *
 * <p>Extends {@link ShadowMarker} with support for custom {@link View} icons ({@link
 * #getIconView()}, {@link #setIconView(View)}) and {@link AdvancedMarkerOptions.CollisionBehavior}
 * tracking for headless JVM testing.
 */
@Implements(AdvancedMarker.class)
public class ShadowAdvancedMarker extends ShadowMarker {

  @RealObject private AdvancedMarker realAdvancedMarker;
  private View iconView;
  private int collisionBehavior = AdvancedMarkerOptions.CollisionBehavior.REQUIRED;

  @Implementation
  protected View getIconView() {
    return iconView;
  }

  @Implementation
  protected void setIconView(View iconView) {
    if (iconView != null && iconView.getParent() != null) {
      throw new IllegalArgumentException("View already has a parent, can not be used as Marker");
    }
    this.iconView = iconView;
  }

  /**
   * Returns the {@link AdvancedMarkerOptions.CollisionBehavior} configured when this marker was
   * added to the map.
   */
  public int getCollisionBehavior() {
    return collisionBehavior;
  }

  /** Sets the {@link AdvancedMarkerOptions.CollisionBehavior} for this marker. */
  public void setCollisionBehavior(int collisionBehavior) {
    this.collisionBehavior = collisionBehavior;
  }

  @Implementation
  @Override
  public String toString() {
    return String.format(
        "AdvancedMarker(title=%s, position=%s, snippet=%s, visible=%s, collisionBehavior=%d, hasIconView=%s, infoWindowShown=%s, tag=%s)",
        getTitle() != null ? "\"" + getTitle() + "\"" : "null",
        getPosition(),
        getSnippet() != null ? "\"" + getSnippet() + "\"" : "null",
        isVisible(),
        collisionBehavior,
        iconView != null,
        isInfoWindowShown(),
        getTag());
  }
}

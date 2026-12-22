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

package com.google.maps.android.robolectric.shadows

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.AdvancedMarker
import com.google.android.gms.maps.model.AdvancedMarkerOptions
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapCapabilities
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PinConfig
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.robolectric.MapsRobolectricTestRunner
import com.google.maps.android.robolectric.advancedMarkers
import com.google.maps.android.robolectric.click
import com.google.maps.android.robolectric.collisionBehavior
import com.google.maps.android.robolectric.contentDescription
import com.google.maps.android.robolectric.createTestMap
import com.google.maps.android.robolectric.dragTo
import com.google.maps.android.robolectric.markers
import com.google.maps.android.robolectric.pinConfig
import com.google.maps.android.robolectric.pixelColorAt
import com.google.maps.android.robolectric.powerassert.assertMap
import com.google.maps.android.robolectric.powerassert.assertMarker
import com.google.maps.android.robolectric.powerassert.hasAdvancedMarkersAvailable
import com.google.maps.android.robolectric.powerassert.hasMarkerWithContentDescription
import com.google.maps.android.robolectric.powerassert.isAdvancedMarker
import com.google.maps.android.robolectric.setAdvancedMarkersAvailable
import com.google.maps.android.robolectric.shadow
import com.google.maps.android.robolectric.truth.meters
import com.google.maps.android.robolectric.withTestMap
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.google.maps.android.robolectric.truth.GoogleMapSubject.Companion.assertThat as assertThatMap
import com.google.maps.android.robolectric.truth.MarkerSubject.Companion.assertThat as assertThatMarker

@RunWith(MapsRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AdvancedMarkerRobolectricTest {

  private lateinit var activity: Activity
  private val boulder = LatLng(40.0150, -105.2705)
  private val denver = LatLng(39.7392, -104.9903)

  @Before
  fun setUp() {
    activity = Robolectric.buildActivity(Activity::class.java).create().get()
  }

  @Test
  fun addMarkerWithAdvancedMarkerOptions_returnsAdvancedMarkerInstance() = withTestMap {
    val iconView = TextView(activity).apply { text = "HQ" }
    val added = addMarker(
      AdvancedMarkerOptions()
        .position(boulder)
        .title("Boulder HQ")
        .snippet("Engineering")
        .contentDescription("Boulder headquarters pin")
        .collisionBehavior(AdvancedMarkerOptions.CollisionBehavior.OPTIONAL_AND_HIDES_LOWER_PRIORITY)
        .iconView(iconView)
        .draggable(true)
        .alpha(0.8f),
    )
    addMarker(MarkerOptions().position(denver).title("Denver Standard"))

    assertThat(added).isInstanceOf(AdvancedMarker::class.java)
    val advancedMarker = added as AdvancedMarker
    assertThat(advancedMarker.iconView).isSameInstanceAs(iconView)
    assertThat(advancedMarker.collisionBehavior)
      .isEqualTo(AdvancedMarkerOptions.CollisionBehavior.OPTIONAL_AND_HIDES_LOWER_PRIORITY)
    assertThat(advancedMarker.contentDescription).isEqualTo("Boulder headquarters pin")
    assertThat(markers).hasSize(2)
    assertThat(advancedMarkers).containsExactly(advancedMarker)

    assertThatMap(this)
      .hasMarkerCount(2)
      .hasAdvancedMarkerCount(1)
      .hasMarkerWithContentDescription("Boulder headquarters pin")
      .isAdvancedMarker()
      .hasTitle("Boulder HQ")
      .hasSnippet("Engineering")
      .hasIconView(iconView)
      .hasCollisionBehavior(AdvancedMarkerOptions.CollisionBehavior.OPTIONAL_AND_HIDES_LOWER_PRIORITY)
      .isDraggable()
      .hasAlpha(0.8f)
      .isAt(boulder, tolerance = 1.meters)
  }

  @Test
  fun advancedMarker_supportsClicksInfoWindowDragAndRemoval() = withTestMap {
    val marker = checkNotNull(
      addMarker(
        AdvancedMarkerOptions()
          .position(boulder)
          .title("Interactive Pin"),
      ),
    ) as AdvancedMarker

    var clickedMarker: Any? = null
    setOnMarkerClickListener {
      clickedMarker = it
      false
    }

    marker.click()

    assertThat(clickedMarker).isSameInstanceAs(marker)
    assertThatMarker(marker)
      .isAdvancedMarker()
      .isInfoWindowShown()
    assertThatMap(this).hasActiveInfoWindowWithTitle("Interactive Pin")

    marker.dragTo(denver)
    assertThatMarker(marker).isAt(denver, tolerance = 1.meters)

    marker.remove()
    assertThatMap(this)
      .hasNoMarkers()
      .hasAdvancedMarkerCount(0)
      .hasNoActiveInfoWindow()
  }

  @Test
  fun advancedMarkerSetIconView_updatesViewAndRejectsAttachedView() = withTestMap {
    val marker = addMarker(
      AdvancedMarkerOptions().position(boulder).title("Dynamic View"),
    ) as AdvancedMarker

    val freshView = View(activity)
    marker.setIconView(freshView)
    assertThat(marker.iconView).isSameInstanceAs(freshView)

    marker.setIconView(null)
    assertThat(marker.iconView).isNull()

    val parent = FrameLayout(activity)
    val attachedView = View(activity)
    parent.addView(attachedView)

    assertThrows(IllegalArgumentException::class.java) {
      marker.setIconView(attachedView)
    }
  }

  @Test
  fun fromPinConfig_createsInspectableBitmapDescriptor() = withTestMap {
    val pinConfig = PinConfig.builder()
      .setBackgroundColor(Color.BLUE)
      .setBorderColor(Color.YELLOW)
      .setGlyph(PinConfig.Glyph("A", Color.WHITE))
      .build()

    val descriptor = BitmapDescriptorFactory.fromPinConfig(pinConfig)
    val marker = addMarker(
      AdvancedMarkerOptions()
        .position(boulder)
        .title("Pin A")
        .icon(descriptor),
    ) as AdvancedMarker

    assertThat(marker.pinConfig).isSameInstanceAs(pinConfig)
    assertThatMarker(marker)
      .isAdvancedMarker()
      .hasPinBackgroundColor(Color.BLUE)
      .hasPinBorderColor(Color.YELLOW)
      .hasPinGlyphText("A")

    val sameConfigDescriptor = BitmapDescriptorFactory.fromPinConfig(
      PinConfig.builder()
        .setBackgroundColor(Color.BLUE)
        .setBorderColor(Color.YELLOW)
        .setGlyph(PinConfig.Glyph("A", Color.WHITE))
        .build(),
    )
    val differentGlyphDescriptor = BitmapDescriptorFactory.fromPinConfig(
      PinConfig.builder()
        .setBackgroundColor(Color.BLUE)
        .setBorderColor(Color.YELLOW)
        .setGlyph(PinConfig.Glyph("B", Color.WHITE))
        .build(),
    )
    assertThat(descriptor.shadow).isEqualTo(sameConfigDescriptor.shadow)
    assertThat(descriptor.shadow).isNotEqualTo(differentGlyphDescriptor.shadow)
  }

  @Test
  fun canvasRendering_drawsIconViewAndPinConfigMarkers() {
    val map = createTestMap(width = 200, height = 200)
    map.moveCamera(CameraUpdateFactory.newLatLngZoom(boulder, 14f))

    val iconView = View(activity).apply {
      setBackgroundColor(Color.MAGENTA)
      minimumWidth = 20
      minimumHeight = 20
    }
    map.addMarker(
      AdvancedMarkerOptions()
        .position(boulder)
        .anchor(0.5f, 0.5f)
        .iconView(iconView),
    )

    assertThatMap(map).hasPixelColorAt(boulder, Color.MAGENTA)

    val pinMap = createTestMap(width = 200, height = 200)
    pinMap.moveCamera(CameraUpdateFactory.newLatLngZoom(boulder, 14f))
    val greenPin = PinConfig.builder()
      .setBackgroundColor(Color.GREEN)
      .setBorderColor(Color.GREEN)
      .setGlyph(PinConfig.Glyph(Color.GREEN))
      .build()
    pinMap.addMarker(
      AdvancedMarkerOptions()
        .position(boulder)
        .icon(BitmapDescriptorFactory.fromPinConfig(greenPin)),
    )

    val point = pinMap.projection.toScreenLocation(boulder)
    assertThat(pinMap.pixelColorAt(point.x, point.y - 12)).isEqualTo(Color.GREEN)
  }

  @Test
  fun canvasRendering_drawsPinConfigBitmapGlyphAndDefaultAdvancedPin() {
    val map = createTestMap(width = 200, height = 200)
    map.moveCamera(CameraUpdateFactory.newLatLngZoom(boulder, 14f))

    val glyphBitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.CYAN)
    }
    val bitmapPin = PinConfig.builder()
      .setBackgroundColor(Color.BLACK)
      .setBorderColor(Color.BLACK)
      .setGlyph(PinConfig.Glyph(BitmapDescriptorFactory.fromBitmap(glyphBitmap)))
      .build()

    map.addMarker(
      AdvancedMarkerOptions()
        .position(boulder)
        .icon(BitmapDescriptorFactory.fromPinConfig(bitmapPin)),
    )

    val point = map.projection.toScreenLocation(boulder)
    assertThat(map.pixelColorAt(point.x, point.y - 12)).isEqualTo(Color.CYAN)

    val defaultMap = createTestMap(width = 200, height = 200)
    defaultMap.moveCamera(CameraUpdateFactory.newLatLngZoom(boulder, 14f))
    defaultMap.addMarker(AdvancedMarkerOptions().position(boulder))
    val defaultPoint = defaultMap.projection.toScreenLocation(boulder)
    assertThat(defaultMap.pixelColorAt(defaultPoint.x, defaultPoint.y - 12))
      .isEqualTo(PinConfig.DEFAULT_PIN_GLYPH_COLOR)
  }

  @Test
  fun mapCapabilities_defaultsToAdvancedMarkersAvailableAndNotifiesListeners() = withTestMap {
    assertThat(mapCapabilities.isAdvancedMarkersAvailable).isTrue()
    assertThat(mapCapabilities.isDataDrivenStylingAvailable).isFalse()
    assertThatMap(this).hasAdvancedMarkersAvailable()

    val events = mutableListOf<Boolean>()
    val listener = GoogleMap.OnMapCapabilitiesChangedListener { capabilities: MapCapabilities ->
      events += capabilities.isAdvancedMarkersAvailable
    }
    addOnMapCapabilitiesChangedListener(listener)

    setAdvancedMarkersAvailable(false)
    assertThat(mapCapabilities.isAdvancedMarkersAvailable).isFalse()
    assertThatMap(this).doesNotHaveAdvancedMarkersAvailable()
    assertThat(events).containsExactly(false)

    removeOnMapCapabilitiesChangedListener(listener)
    setAdvancedMarkersAvailable(true)
    assertThat(events).containsExactly(false)
  }

  @Test
  fun markerOptionsContentDescription_isTransferredToMarkerAndPreservedInOptions() = withTestMap {
    val standardOptions = MarkerOptions()
      .position(denver)
      .title("Denver")
      .contentDescription("Standard accessible description")
    val standardMarker = checkNotNull(addMarker(standardOptions))

    assertThat(standardOptions.shadow.contentDescription).isEqualTo("Standard accessible description")
    assertThatMarker(standardMarker).hasContentDescription("Standard accessible description")

    assertMap(
      hasAdvancedMarkersAvailable() &&
        hasMarkerWithContentDescription("Standard accessible description"),
    )

    val advancedMarker = checkNotNull(
      addMarker(
        AdvancedMarkerOptions()
          .position(boulder)
          .title("Boulder")
          .contentDescription("Advanced accessible description"),
      ),
    )
    advancedMarker.assertMarker(
      advancedMarker.isAdvancedMarker() &&
        advancedMarker.contentDescription == "Advanced accessible description",
    )
  }
}

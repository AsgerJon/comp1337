package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals

class ByteSizeTest {
  private fun texts(vararg bytes: Long): List<String> =
    bytes.map { ByteSize.text(it) }

  @Test
  fun bytesStayBytesBelowAThousand() {
    assertEquals(listOf("0 bytes", "999 bytes"), texts(0, 999))
  }

  @Test
  fun kilobytesRoundToOneDecimalBelowTen() {
    assertEquals(
      listOf("1.0 kB", "1.2 kB", "1.3 kB", "9.9 kB"),
      texts(1_000, 1_249, 1_250, 9_949),
    )
  }

  @Test
  fun fromTenUpThereAreNoDecimals() {
    assertEquals(
      listOf("10 kB", "531 kB", "532 kB", "1000 kB"),
      texts(9_950, 531_499, 531_500, 999_999),
    )
  }

  @Test
  fun megabytesAndGigabytesFollowTheSameRule() {
    assertEquals(
      listOf("1.0 MB", "1.3 MB", "531 MB", "1000 MB"),
      texts(1_000_000, 1_300_000, 531_068_128, 999_999_999),
    )
    assertEquals(
      listOf("1.0 GB", "1.6 GB", "8.1 GB", "12 GB"),
      texts(1_000_000_000, 1_646_573_056, 8_098_525_600, 12_400_000_000),
    )
  }

  @Test
  fun noSizeIsTooBig() {
    assertEquals(
      listOf("2904541996 GB", "9223372037 GB"),
      texts(2_904_541_995_764_922_664, Long.MAX_VALUE),
    )
  }

  @Test
  fun progressIsInWholeMegabytes() {
    assertEquals("0 of 1 MB", ByteSize.progress(999_999, 1_999_999))
    assertEquals(
      "312 of 1646 MB",
      ByteSize.progress(312_500_000, 1_646_573_056),
    )
  }
}

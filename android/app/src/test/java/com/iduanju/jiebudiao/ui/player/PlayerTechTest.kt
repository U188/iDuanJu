package com.iduanju.jiebudiao.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTechTest {
    @Test fun dolbyProfileParsing() {
        assertEquals(5, TechTags.dolbyProfileOf("dvh1.05.06.BL0"))
        assertEquals(7, TechTags.dolbyProfileOf("dvhe.07.06.BL0"))
        assertEquals(8, TechTags.dolbyProfileOf("dvh1.08.06.BL0"))
        assertEquals(8, TechTags.dolbyProfileOf("dvh0.08.07"))
        assertEquals(10, TechTags.dolbyProfileOf("dvav.10.01"))
        assertEquals(0, TechTags.dolbyProfileOf("hvc1.1.6.L150.B0"))
        assertEquals(0, TechTags.dolbyProfileOf(null))
        assertEquals(0, TechTags.dolbyProfileOf("dvh1"))
        assertEquals(0, TechTags.dolbyProfileOf("dvh1.xx"))
    }

    @Test fun hdrBaseLayerFlags() {
        // P5 has no compatible base layer; P7/P8 and plain HDR10/HLG do.
        org.junit.Assert.assertFalse(TechTags(range = "DV P5", dvProfile = 5).hasHdrBaseLayer)
        org.junit.Assert.assertTrue(TechTags(range = "DV P7", dvProfile = 7).hasHdrBaseLayer)
        org.junit.Assert.assertTrue(TechTags(range = "DV P8.1", dvProfile = 8).hasHdrBaseLayer)
        org.junit.Assert.assertTrue(TechTags(range = "HDR10").hasHdrBaseLayer)
        org.junit.Assert.assertTrue(TechTags(range = "HLG").hasHdrBaseLayer)
        org.junit.Assert.assertFalse(TechTags(range = "SDR").hasHdrBaseLayer)
    }
}

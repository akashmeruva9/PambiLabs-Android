package com.pambilabs.core.data.location

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AddressPartsTest {
    @Test
    fun `a full Indian address gives the street, the city and the pin code`() {
        val guess =
            AddressParts(
                featureName = "12",
                thoroughfare = "MG Road",
                subLocality = "Indiranagar",
                locality = "Bengaluru",
                postalCode = "560038",
                countryCode = "IN",
            ).toGuess()

        assertEquals(AddressGuess("12, MG Road, Indiranagar", "Bengaluru", "560038"), guess)
    }

    @Test
    fun `a feature name that repeats the street is not said twice`() {
        val guess =
            AddressParts(
                featureName = "MG Road",
                thoroughfare = "MG Road",
                locality = "Pune",
                countryCode = "IN",
            ).toGuess()

        assertEquals("MG Road", guess?.line)
    }

    @Test
    fun `a pin code that is not six digits is left out, and the district stands in for a missing city`() {
        val guess =
            AddressParts(
                thoroughfare = "Ring Road",
                subAdminArea = "Pune",
                postalCode = "4110",
                countryCode = "IN",
            ).toGuess()

        assertEquals(AddressGuess("Ring Road", "Pune", ""), guess)
        assertEquals("", AddressParts(locality = "Pune", postalCode = "011001", countryCode = "IN").toGuess()?.pincode)
    }

    @Test
    fun `the first address line is used when the parts say nothing about the street`() {
        val guess =
            AddressParts(
                firstLine = "Near Station, Pune, Maharashtra",
                locality = "Pune",
                countryCode = "IN",
            ).toGuess()

        assertEquals("Near Station", guess?.line)
    }

    @Test
    fun `an address outside India or with nothing in it is no guess`() {
        assertNull(AddressParts(thoroughfare = "Main St", locality = "Dubai", countryCode = "AE").toGuess())
        assertNull(AddressParts(countryCode = "IN").toGuess())
    }
}

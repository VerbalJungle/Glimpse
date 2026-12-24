package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodeClassifierTest {

    @Test
    fun classifiesUrls() {
        assertEquals(BarcodeKind.URL, classifyBarcode("https://grapheneos.org"))
        assertEquals(BarcodeKind.URL, classifyBarcode("HTTP://example.com"))
    }

    @Test
    fun classifiesWifi() {
        assertEquals(BarcodeKind.WIFI, classifyBarcode("WIFI:T:WPA;S:Home;P:secret;;"))
    }

    @Test
    fun classifiesEmail() {
        assertEquals(BarcodeKind.EMAIL, classifyBarcode("mailto:info@example.org"))
        assertEquals(BarcodeKind.EMAIL, classifyBarcode("MATMSG:TO:a@b.de;SUB:Hi;BODY:Test;;"))
    }

    @Test
    fun classifiesPhoneAndContact() {
        assertEquals(BarcodeKind.PHONE, classifyBarcode("tel:+49123456"))
        assertEquals(BarcodeKind.CONTACT, classifyBarcode("BEGIN:VCARD\nVERSION:3.0\nFN:Ada\nEND:VCARD"))
        assertEquals(BarcodeKind.CONTACT, classifyBarcode("MECARD:N:Lovelace,Ada;;"))
    }

    @Test
    fun classifiesPlainTextAndBlank() {
        assertEquals(BarcodeKind.TEXT, classifyBarcode("Hello Glimpse"))
        assertEquals(BarcodeKind.OTHER, classifyBarcode("   "))
    }
}

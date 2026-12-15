package com.zeusvault.core

import com.zeusvault.core.importer.DocumentReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentReaderTest {

    @Test fun keepNoteWithACreditCard() {
        val note = """
            Cards
            HDFC Regalia credit card
            4111 1111 1111 1111
            Valid thru 11/31
            CVV 123
            Name: RAVI SHAH
            Limit Rs 3,00,000
        """.trimIndent()
        val r = DocumentReader.read(note)
        assertTrue(r.cvvDropped)
        val card = r.found.single()
        assertEquals("credit_card", card.typeId)
        assertEquals("HDFC Bank", card.fields["bank"])
        assertEquals("1111", card.fields["last4"])
        assertEquals("11/31", card.fields["valid_till"])
        assertEquals("Visa", card.fields["network"])
        assertEquals("Ravi Shah", card.fields["holder"])
        assertEquals("300000", card.fields["limit"])
        assertEquals("4111111111111111", card.secrets["number"])
        // The CVV is not anywhere in what would be saved or shown.
        val everything = (card.fields.values + card.secrets.values + card.shown.map { it.second }).joinToString(" ")
        assertFalse(everything.contains("123"))
        assertTrue(card.shown.none { it.second.contains("4111") })
    }

    @Test fun twoCardsKeepTheirOwnDetails() {
        val note = """
            ICICI Amazon Pay credit card 5555 5555 5555 4444 exp 08/29
            SBI debit card 4012 8888 8888 1881 valid till 02/2030
        """.trimIndent()
        val r = DocumentReader.read(note)
        assertFalse(r.cvvDropped)
        assertEquals(2, r.found.size)
        val (a, b) = r.found
        assertEquals("credit_card", a.typeId); assertEquals("ICICI Bank", a.fields["bank"]); assertEquals("08/29", a.fields["valid_till"]); assertEquals("Mastercard", a.fields["network"])
        assertEquals("debit_card", b.typeId); assertEquals("State Bank of India", b.fields["bank"]); assertEquals("02/30", b.fields["valid_till"])
    }

    @Test fun validFromAndThruPicksTheExpiry() {
        val r = DocumentReader.read("Axis Bank card 4111111111111111 valid from 03/24 valid thru 03/29")
        assertEquals("03/29", r.found.single().fields["valid_till"])
    }

    @Test fun numbersThatAreNotCardsAreIgnored() {
        val r = DocumentReader.read("Order 1234 5678 9012 3456 shipped. Call 1800 419 0610. Ref 4111 1111 1111 1112")
        assertTrue(r.found.none { it.typeId.endsWith("_card") })
    }

    @Test fun bankAccountWithIfsc() {
        val r = DocumentReader.read("Kotak savings account\nA/c No: 1234 5678 9012\nIFSC: KKBK0000958\nAccount holder: Meera Shah")
        val a = r.found.single { it.typeId == "bank_account" }
        assertEquals("123456789012", a.fields["account_no"])
        assertEquals("KKBK0000958", a.fields["ifsc"])
        assertEquals("Kotak Mahindra Bank", a.fields["bank"])
        assertEquals("Savings", a.fields["account_type"])
        assertEquals("Meera Shah", a.fields["holders"])
    }

    @Test fun bankFromIfscWhenNotNamed() {
        val r = DocumentReader.read("Account number 50100123456789 IFSC HDFC0001234")
        assertEquals("HDFC Bank", r.found.single { it.typeId == "bank_account" }.fields["bank"])
    }

    @Test fun loginsWithPasswords() {
        val note = """
            HDFC NetBanking
            Customer ID: 12345678
            Password: t7#Kq2v!x
            MPIN: 4321

            Netflix
            Email: ravi@gmail.com
            Password: Popcorn#2024
        """.trimIndent()
        val logins = DocumentReader.read(note).found.filter { it.typeId == "login" }
        assertEquals(2, logins.size)
        assertEquals("HDFC Bank", logins[0].fields["name"]); assertEquals("12345678", logins[0].fields["username"])
        assertEquals("t7#Kq2v!x", logins[0].secrets["password"]); assertEquals("4321", logins[0].secrets["txn_pin"])
        assertEquals("ravi@gmail.com", logins[1].fields["username"]); assertEquals("Popcorn#2024", logins[1].secrets["password"])
        assertTrue(logins.all { l -> l.shown.none { it.second.contains("Popcorn") || it.second.contains("t7#") } })
    }

    @Test fun idsGoToMyProfileAndEmailsAreNotUpi() {
        val r = DocumentReader.read("PAN ABCDE1234F\nAadhaar 2341 2341 2346\nUPI ravi.shah@okhdfcbank\nmail ravi@gmail.com\nPassport no: K1234567")
        val profile = r.found.filter { it.toProfile }.associate { it.fields.keys.single() to it.fields.values.single() }
        assertEquals("ABCDE1234F", profile["pan"])
        assertEquals("K1234567", profile["passport"])
        assertEquals(listOf("ravi.shah@okhdfcbank"), r.found.filter { it.typeId == "upi_id" }.map { it.fields["upi"] })
    }

    @Test fun nothingUsefulFindsNothing() {
        assertTrue(DocumentReader.read("Shopping: milk, eggs, bread\nCall mom at 6").found.isEmpty())
        assertNull(DocumentReader.bankIn("milk eggs bread"))
    }

    @Test fun wordDocxTextIsReadAndFiled() {
        val xml = """<?xml version="1.0"?><w:document xmlns:w="w"><w:body>
            <w:p><w:r><w:t>Axis Bank credit card</w:t></w:r></w:p>
            <w:p><w:r><w:t>Card no 4111 1111 1111 1111</w:t></w:r><w:r><w:tab/><w:t>Exp 07/28</w:t></w:r></w:p>
            <w:p><w:r><w:t>Notes &amp; limits</w:t></w:r></w:p>
            </w:body></w:document>"""
        val bytes = java.io.ByteArrayOutputStream().also { bo ->
            java.util.zip.ZipOutputStream(bo).use { z ->
                z.putNextEntry(java.util.zip.ZipEntry("[Content_Types].xml")); z.write("<Types/>".toByteArray()); z.closeEntry()
                z.putNextEntry(java.util.zip.ZipEntry("word/document.xml")); z.write(xml.toByteArray()); z.closeEntry()
            }
        }.toByteArray()
        val text = com.zeusvault.core.importer.TextExtract.docxText(bytes.inputStream())
        assertTrue(text, text.contains("Notes & limits"))
        val card = DocumentReader.read(text).found.single()
        assertEquals("Axis Bank", card.fields["bank"])
        assertEquals("07/28", card.fields["valid_till"])
    }

    @Test fun aLoginTakesItsNameFromItsOwnParagraph() {
        val note = listOf("HDFC Regalia credit card", "4111 1111 1111 1111", "Valid thru 11/31", "", "Netflix", "Email: ravi@gmail.com", "Password: Popcorn#2024").joinToString(System.lineSeparator().takeLast(1))
        val login = DocumentReader.read(note).found.single { it.typeId == "login" }
        assertEquals("Netflix", login.fields["name"])
        assertNull(login.fields["website"])
        // The same note with Windows line endings and indented lines.
        assertEquals("Netflix", DocumentReader.read(note.replace("\n", "\r\n  ")).found.single { it.typeId == "login" }.fields["name"])
    }
}

package com.zeusvault.core

import com.zeusvault.core.importer.DocumentReader
import com.zeusvault.core.importer.MediclaimReader
import com.zeusvault.core.schema.Mediclaim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Reading Mediclaim policy schedules (as text from a PDF or a photo) and the renewal rules. */
class MediclaimTest {

    private val starSchedule = """
        STAR HEALTH AND ALLIED INSURANCE CO. LTD.
        Policy Schedule
        Product Name : Family Health Optima Insurance Plan
        Policy No. : P/151112/01/2026/004321
        Policy Period : From 12/03/2026 00:00 hrs To Midnight of 11/03/2027
        Proposer Name : Mr. RAVI SHAH
        Type of Policy: Floater
        Sum Insured (Rs.) : 5,00,000
        Cumulative Bonus : 50,000
        Insured Persons Details
        Sr. Name Relationship Date of Birth Gender
        1 Ravi Shah Self 07/09/1985 Male
        2 Meera Shah Spouse 12/03/1990 Female
        3 Aarav Shah Son 05/06/2016 Male
        Total Premium (incl. GST) : Rs. 27,400.00
        Nominee Name : Meera Shah
        Claims are settled in-house by Star Health. Toll Free 1800 425 2255
        Room Rent : Single private A/C room
        Co-payment: 20% for insured persons above 60 years
        Agent Name : R. Mehta
    """.trimIndent()

    private val ergoSchedule = """
        HDFC ERGO General Insurance Company Limited
        Optima Secure - Individual Health Insurance Policy
        Policy Number: 2856 2034 1122 9001
        Plan: Optima Secure
        Policy Start Date: 01-Apr-2026
        Policy End Date: 31-Mar-2027
        Basic Sum Insured: 10 Lakh
        Super Top-up Sum Insured: 1 Crore
        Premium Amount : ₹18,950
        TPA: In-house claims team
        Customer Care: 022 6234 6234
        Insured Member: Ramesh Shah (Father)
    """.trimIndent()

    private val photoText = """
        niva bupa
        HEALTH COMPANION
        Policy No 31221548202600
        Period of Insurance 15 Jan 2026 to 14 Jan 2027
        Sum Insured 7.5 Lakhs
        Premium Paid 21,120
        TPA : Not applicable
        Meera Shah | Spouse
        Ravi Shah | Self
    """.trimIndent()

    @Test fun readsAStarHealthSchedule() {
        val f = MediclaimReader.read(starSchedule)!!
        assertEquals("health_insurance", f.typeId)
        assertEquals("Star Health", f.fields["company"])
        assertEquals("Family Health Optima Insurance Plan", f.fields["plan"])
        assertEquals("P/151112/01/2026/004321", f.fields["policy_no"])
        assertEquals("Family floater", f.fields["policy_type"])
        assertEquals("500000", f.fields["sum_assured"])
        assertEquals("50000", f.fields["bonus"])
        assertEquals("2026-03-12", f.fields["start"])
        assertEquals("2027-03-11", f.fields["next_due"])
        assertEquals("27400", f.fields["premium"])
        assertEquals("Insurer (in-house)", f.fields["tpa"])
        assertEquals("18004252255", f.fields["tpa_phone"])
        assertEquals("Meera Shah", f.fields["nominee"])
        assertEquals("Ravi Shah, Meera Shah, Aarav Shah", f.fields["members"])
        assertEquals("Ravi Shah", f.fields["holder"])
        assertEquals("20", f.fields["copay"])
        assertEquals("Single private A/C room", f.fields["room_rent"])
        assertEquals("R. Mehta", f.fields["advisor"])
        // The review shows the policy number masked.
        assertTrue(f.shown.any { it.first == "Policy number" && it.second == "•••• 4321" })
    }

    @Test fun readsMonthNamesLakhsAndCrores() {
        val f = MediclaimReader.read(ergoSchedule)!!
        assertEquals("HDFC ERGO", f.fields["company"])
        assertEquals("Super top-up", f.fields["policy_type"])
        assertEquals("1000000", f.fields["sum_assured"])
        assertEquals("10000000", f.fields["top_up"])   // 1 crore
        assertEquals("2026-04-01", f.fields["start"])
        assertEquals("2027-03-31", f.fields["next_due"])
        assertEquals("18950", f.fields["premium"])
        assertEquals("Ramesh Shah", f.fields["members"])
    }

    @Test fun readsPhotoTextWithPipesAndDecimalLakhs() {
        val f = MediclaimReader.read(photoText)!!
        assertEquals("Niva Bupa", f.fields["company"])
        assertEquals("750000", f.fields["sum_assured"])
        assertEquals("2026-01-15", f.fields["start"])
        assertEquals("2027-01-14", f.fields["next_due"])
        assertEquals("21120", f.fields["premium"])
        assertEquals("Meera Shah, Ravi Shah", f.fields["members"])
    }

    @Test fun otherDocumentsAreNotTakenForAPolicy() {
        assertNull(MediclaimReader.read("HDFC Regalia credit card\n4111 1111 1111 1111\nValid thru 11/31"))
        assertNull(MediclaimReader.read("LIC Jeevan Anand\nPolicy No 123456789\nSum Assured 5,00,000\nMaturity 2033"))
        // A health word alone, with nothing to fill in, is left to the general reader.
        assertNull(MediclaimReader.read("Our cashless policy for hospitalisation is explained on the website."))
    }

    @Test fun theGeneralReaderListsThePolicyFirst() {
        val r = DocumentReader.read(starSchedule)
        assertEquals("health_insurance", r.found.first().typeId)
    }

    @Test fun datesAndAmountsInScheduleForms() {
        assertEquals(LocalDate.of(2026, 3, 12), MediclaimReader.date("12/03/2026"))
        assertEquals(LocalDate.of(2026, 3, 12), MediclaimReader.date("12.03.2026"))
        assertEquals(LocalDate.of(2026, 3, 12), MediclaimReader.date("12-Mar-2026"))
        assertEquals(LocalDate.of(2026, 3, 12), MediclaimReader.date("12th March 2026"))
        assertEquals(LocalDate.of(2026, 3, 12), MediclaimReader.date("March 12, 2026"))
        assertNull(MediclaimReader.date("31/02/2026"))
        assertEquals(BigDecimal("500000"), MediclaimReader.money("5", "Lakh"))
        assertEquals(BigDecimal("750000"), MediclaimReader.money("7.5", "lacs"))
        assertEquals(BigDecimal("10000000"), MediclaimReader.money("1", "crore"))
        assertEquals(BigDecimal("500000"), MediclaimReader.money("5,00,000", ""))
    }

    @Test fun renewalStatesAndWords() {
        val today = LocalDate.of(2026, 12, 16)
        assertEquals(Mediclaim.Renewal.OK, Mediclaim.renewal("2027-03-11", today))
        assertEquals(Mediclaim.Renewal.SOON, Mediclaim.renewal("2027-01-10", today))
        assertEquals(Mediclaim.Renewal.URGENT, Mediclaim.renewal("2026-12-20", today))
        assertEquals(Mediclaim.Renewal.LAPSED, Mediclaim.renewal("2026-12-10", today))
        assertEquals(Mediclaim.Renewal.NONE, Mediclaim.renewal(null, today))
        assertEquals("Renews in 4 days", Mediclaim.renewalText("2026-12-20", today))
        assertEquals("Renews tomorrow", Mediclaim.renewalText("2026-12-17", today))
        assertEquals("Ended 6 days ago, renew now", Mediclaim.renewalText("2026-12-10", today))
        assertEquals(BigDecimal("1500000"), Mediclaim.cover(mapOf("sum_assured" to "500000", "top_up" to "1000000")))
    }
}

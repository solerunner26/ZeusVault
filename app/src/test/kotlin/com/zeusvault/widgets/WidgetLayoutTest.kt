package com.zeusvault.widgets

import android.graphics.Bitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.session.AmbientData
import com.zeusvault.core.session.AmbientDue
import com.zeusvault.core.session.AmbientSource
import com.zeusvault.core.session.Settings
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The home screen widgets' real layouts, rendered with the Glance test harness. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class WidgetLayoutTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dues = listOf(
        AmbientDue("a", "Car insurance renewal", "icici", LocalDate.now().minusDays(2).toString(), 987_000, 7, "OVERDUE", "OTHER", null, null, 1, "record"),
        AmbientDue("b", "LIC premium", "lic", LocalDate.now().plusDays(3).toString(), 2_458_000, 7, "OPEN", "PREMIUM", null, null, 2, "record"),
        AmbientDue("c", "RBL card bill", "rbl", LocalDate.now().plusDays(5).toString(), null, 7, "OPEN", "CARD_BILL", "4295", null, 3, "record"),
    )
    private val data = AmbientData(dues = dues, spentPaise = 4_231_000, dueThisMonthPaise = 4_679_000,
        sources = listOf(AmbientSource("RBL credit card", "rbl", 1_608_000), AmbientSource("UPI", null, 1_269_000)), lastSixMonths = listOf(1, 2, 3, 4, 5, 6))
    private val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    @Test fun duesWideHidesAmountsByDefaultAndPutsOverdueFirst() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 110.dp))
        setContext(ctx)
        provideComposable { DuesUi.Content(ctx, data, Settings()) }
        onNode(hasText("Upcoming dues")).assertExists()
        onNode(hasText("2 days late")).assertExists()
        onNode(hasText("In 3 days")).assertExists()
        onAllNodes(hasText("₹ ••••")).assertAny(hasText("₹ ••••"))
        onNode(hasText("₹24,580")).assertDoesNotExist()
    }

    @Test fun duesShowsAmountsWhenAllowed() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 110.dp))
        setContext(ctx)
        provideComposable { DuesUi.Content(ctx, data, Settings(widgetsShowAmounts = true)) }
        onNode(hasText("₹24,580")).assertExists()
        onNode(hasText("₹46,790 this month")).assertExists()
    }

    @Test fun duesSmallShowsTheNextOne() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(110.dp, 110.dp))
        setContext(ctx)
        provideComposable { DuesUi.Content(ctx, data, Settings()) }
        onNode(hasText("Next due")).assertExists()
        onNode(hasText("Car insurance renewal")).assertExists()
    }

    @Test fun duesAllPaid() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 110.dp))
        setContext(ctx)
        provideComposable { DuesUi.Content(ctx, AmbientData(), Settings()) }
        onNode(hasText("All dues paid")).assertExists()
    }

    @Test fun spendingWidget() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 180.dp))
        setContext(ctx)
        provideComposable { SpendUi.Content(ctx, data, Settings(widgetsShowAmounts = true), bmp, bmp) }
        onNode(hasText("Spent this month")).assertExists()
        onNode(hasText("₹42,310")).assertExists()
        onNode(hasText("RBL credit card")).assertExists()
    }
}

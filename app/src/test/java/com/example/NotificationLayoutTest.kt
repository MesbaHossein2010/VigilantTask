package com.example

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.alarm.VigilNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotificationLayoutTest {

    @Test
    fun headsUpLayout_isCompactTwoLineWithoutActionButtons() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parent = FrameLayout(context)
        val headsUpView = LayoutInflater.from(context).inflate(R.layout.notif_action_headsup, parent, false)

        assertNotNull(headsUpView.findViewById<TextView>(R.id.notif_title))
        assertNotNull(headsUpView.findViewById<TextView>(R.id.notif_body))
        assertNull(headsUpView.findViewById<View>(R.id.notif_actions_one))
        assertNull(headsUpView.findViewById<View>(R.id.notif_actions_two))
        assertNull(headsUpView.findViewById<View>(R.id.notif_actions_three))
    }

    @Test
    fun buildActionRemoteViewsSet_bindsCollapsedHeadsUpAndExpandedForOneTwoAndThreeActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pi = PendingIntent.getBroadcast(
            context,
            1,
            Intent("com.example.TEST_ACTION"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        listOf(1, 2, 3).forEach { count ->
            val views = VigilNotificationHelper.buildActionRemoteViewsSet(
                context = context,
                title = "Pay rent",
                collapsedBody = "Due now · 9:00 AM",
                expandedBody = "Due now · 9:00 AM\nCheck receipt",
                primaryLabel = "Done",
                primaryPending = pi,
                secondaryLabel = if (count >= 2) "+10m" else null,
                secondaryPending = if (count >= 2) pi else null,
                tertiaryLabel = if (count >= 3) "Reschedule" else null,
                tertiaryPending = if (count >= 3) pi else null,
            )

            val collapsedApplied = views.collapsed.apply(context, FrameLayout(context))
            val headsUpApplied = views.headsUp.apply(context, FrameLayout(context))
            val expandedApplied = views.expanded.apply(context, FrameLayout(context))

            assertEquals("Pay rent", collapsedApplied.findViewById<TextView>(R.id.notif_title).text.toString())
            assertEquals("Pay rent", headsUpApplied.findViewById<TextView>(R.id.notif_title).text.toString())
            assertEquals("Due now · 9:00 AM", headsUpApplied.findViewById<TextView>(R.id.notif_body).text.toString())

            assertEquals(
                if (count == 1) View.VISIBLE else View.GONE,
                expandedApplied.findViewById<View>(R.id.notif_actions_one).visibility,
            )
            assertEquals(
                if (count == 2) View.VISIBLE else View.GONE,
                expandedApplied.findViewById<View>(R.id.notif_actions_two).visibility,
            )
            assertEquals(
                if (count == 3) View.VISIBLE else View.GONE,
                expandedApplied.findViewById<View>(R.id.notif_actions_three).visibility,
            )
        }
    }
}

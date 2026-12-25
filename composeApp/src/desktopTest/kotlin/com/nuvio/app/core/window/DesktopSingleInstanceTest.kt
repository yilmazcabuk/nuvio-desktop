package com.nuvio.app.core.window

import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DesktopSingleInstanceTest {
    @Test
    fun second_instance_forwards_focus_and_urls_to_primary() {
        val dir = Files.createTempDirectory("nuvio-single-instance-test")
        val focused = CountDownLatch(1)
        val receivedUrls = CopyOnWriteArrayList<String>()
        val urlLatch = CountDownLatch(1)

        val primaryResult = DesktopSingleInstance.acquireOrForward(
            directory = dir,
            launchUrls = emptyList(),
            onFocus = { focused.countDown() },
            onOpenUrl = { url ->
                receivedUrls += url
                urlLatch.countDown()
            },
        )
        val primary = assertIs<SingleInstanceResult.Primary>(primaryResult).handle
        try {
            val secondaryResult = DesktopSingleInstance.acquireOrForward(
                directory = dir,
                launchUrls = listOf("nuvio://addon/install?url=https%3A%2F%2Fexample.com"),
            )
            assertEquals(SingleInstanceResult.ForwardedToExisting, secondaryResult)
            assertTrue(focused.await(3, TimeUnit.SECONDS), "Primary should receive focus notification")
            assertTrue(urlLatch.await(3, TimeUnit.SECONDS), "Primary should receive forwarded URL")
            assertEquals(listOf("nuvio://addon/install?url=https%3A%2F%2Fexample.com"), receivedUrls.toList())
        } finally {
            primary.close()
            Files.walk(dir).sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    @Test
    fun closing_primary_allows_next_instance_to_acquire_lock() {
        val dir = Files.createTempDirectory("nuvio-single-instance-reacquire")
        try {
            val first = assertIs<SingleInstanceResult.Primary>(
                DesktopSingleInstance.acquireOrForward(directory = dir, launchUrls = emptyList()),
            ).handle
            first.close()

            val second = assertIs<SingleInstanceResult.Primary>(
                DesktopSingleInstance.acquireOrForward(directory = dir, launchUrls = emptyList()),
            ).handle
            second.close()
        } finally {
            Files.walk(dir).sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }
}

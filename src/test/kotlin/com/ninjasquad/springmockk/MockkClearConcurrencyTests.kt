package com.ninjasquad.springmockk

import com.ninjasquad.springmockk.example.ExampleService
import io.mockk.mockk
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * Tests that the [MockkClear] registry supports concurrent access, which happens as soon as test
 * classes run in parallel: a class loading a new application context calls `set` for every mock bean
 * it creates, while classes running on already loaded contexts call [MockkClear.get] for the
 * singletons of their own context.
 *
 * @author Blaz Snuderl
 */
class MockkClearConcurrencyTests {
    @Test
    fun `should read the registry while mocks are being registered`() {
        val read = mockk<ExampleService>().clear(MockkClear.AFTER)
        val failure = AtomicReference<Throwable>()
        val start = CountDownLatch(1)

        val writer = Thread {
            start.await()
            repeat(ITERATIONS) { mockk<ExampleService>().clear(MockkClear.AFTER) }
        }
        val reader = Thread {
            start.await()
            repeat(ITERATIONS) { assertThat(MockkClear.get(read)).isEqualTo(MockkClear.AFTER) }
        }
        listOf(writer, reader).forEach {
            it.setUncaughtExceptionHandler { _, throwable -> failure.compareAndSet(null, throwable) }
            it.start()
        }

        start.countDown()
        listOf(writer, reader).forEach { it.join(TIMEOUT.toMillis()) }
        listOf(writer, reader).forEach { assertThat(it.isAlive).isFalse() }
        failure.get()?.let { throw it }
    }

    companion object {
        private const val ITERATIONS = 10_000
        private val TIMEOUT = Duration.ofSeconds(30)
    }
}

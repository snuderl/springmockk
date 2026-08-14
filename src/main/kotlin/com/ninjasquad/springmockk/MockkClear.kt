package com.ninjasquad.springmockk

import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList


/**
 * Clear strategy used on a mock bean.
 *
 * Usually applied to a mock via the [`@MockkBean`][MockkBean] or
 * [`@MockkSpyBean`][MockkSpyBean] annotation but can also be directly
 * applied to any mock in the `ApplicationContext` using the [clear] extension function.
 *
 * @author Phillip Webb
 * @author Sam Brannen
 * @author Jean-Baptiste Nizet
 * @see MockkClearTestExecutionListener
 */
enum class MockkClear {
    /**
     * Reset the mock before the test method runs.
     */
    BEFORE,

    /**
     * Reset the mock after the test method runs.
     */
    AFTER,

    /**
     * Do not reset the mock.
     */
    NONE;

    companion object {
        private class MockkClearEntry(
            val mockRef: WeakReference<Any>,
            @Volatile var clearMode: MockkClear
        )

        // An identity hashmap would be more efficient and was used before.
        // But it would retain references to mocks that aren't used anymore (because the Spring context cache
        // has a limit on the number of cached contexts). See https://github.com/Ninja-Squad/springmockk/issues/97
        // A weak hashmap would be ideal, but it uses equals and hashCode, which would cause hashCode() to be called on the mocks,
        // and confirmVerified calls to fail. See https://github.com/Ninja-Squad/springmockk/issues/27
        // and see MockkClearIntegrationTests
        //
        // This registry is JVM-global, and both of its operations run concurrently when test classes execute in
        // parallel: loading an application context calls set() for every mock bean it creates, while every test
        // method of every already loaded context calls get() for the singletons of that context. A plain list
        // therefore fails with a ConcurrentModificationException. Reads vastly outnumber writes, so the registry
        // is a CopyOnWriteArrayList (iteration never sees a concurrent mutation) and the read-modify-write in
        // set() is serialized on the list.
        private val entries = CopyOnWriteArrayList<MockkClearEntry>()

        internal fun set(mock: Any, clear: MockkClear) {
            require(mock.isMockOrSpy) { "Only mocks can be cleared" }
            synchronized(entries) {
                // Using refersTo is important here to not call equals() on the mock.
                val entry = entries.firstOrNull { it.mockRef.refersTo(mock) }?.apply { clearMode = clear }
                if (entry == null) {
                    entries.add(MockkClearEntry(WeakReference(mock), clear))
                }
            }
        }

        /**
         * Get the [MockkClear] associated with the given mock.
         * @param mock the source mock
         * @return the clear type
         */
        fun get(mock: Any): MockkClear {
            return entries.firstOrNull { it.mockRef.refersTo(mock) }?.clearMode ?: NONE
        }
    }
}

/**
 * Sets the clear mode for the given mock or spy
 */
fun <T : Any> T.clear(clear: MockkClear): T {
    MockkClear.set(this, clear)
    return this
}

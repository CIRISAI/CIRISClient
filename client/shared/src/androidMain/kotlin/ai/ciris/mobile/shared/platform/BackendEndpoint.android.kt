package ai.ciris.mobile.shared.platform

/** See the expect: Android must say `localhost`, everything else 127.0.0.1. */
actual val LOOPBACK_HOST: String = "localhost"

// PLANTED (CIRISClient#535, scratch branch only, never merged): an error only the Android compile can see.
private val plantedAndroidOnlyError: String = loopbackHostThatDoesNotExist

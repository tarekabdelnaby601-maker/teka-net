package com.tarek.tekanet.core

/**
 * Values that both the client and the Firestore rules depend on.
 *
 * The pairing lifetime is enforced on the server as well (see firestore.rules): a code
 * document is accepted while its createdAt is within ten minutes, exactly the ten minutes
 * below. There is no slack on either side, which is why the screen counts down from the
 * document's own createdAt and not from this phone's clock.
 */
object AppConstants {
    /**
     * Eight digits, not six.
     *
     * Six is a million guesses, and any signed-in phone can read a code document by id,
     * so ten minutes was enough to walk a fair part of that space. Eight is a hundred
     * million: the same attack would need years.
     */
    const val PAIRING_CODE_LENGTH = 8
    const val PAIRING_TTL_MINUTES = 10L
    const val PAIRING_TTL_MILLIS = PAIRING_TTL_MINUTES * 60_000L

    const val PIN_MIN_LENGTH = 4
    const val PIN_MAX_LENGTH = 6

    const val PAIRING_DEEP_LINK_SCHEME = "tekanet"
    const val PAIRING_DEEP_LINK_HOST = "pair"

    const val SCHEMA_VERSION = 1
}

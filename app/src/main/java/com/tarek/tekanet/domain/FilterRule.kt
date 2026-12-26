package com.tarek.tekanet.domain

/**
 * When the filter has to start by itself.
 *
 * Two screens show the same list and both have to bring the tunnel up without being asked:
 * the home screen and the apps screen. Written in both, one of them lost the condition and
 * offered a button over a phone that had nothing to enforce, so the rule lives here and both
 * call it.
 *
 * It is not "start the filter whenever it is down": a phone with nothing blocked needs no
 * tunnel, and the owner's rule is that there is no VPN while he uses the bank. It starts
 * when there is something to enforce, the phone is on the network the app works on, and the
 * tunnel is not already up.
 */
object FilterRule {
    fun shouldStart(vpnActive: Boolean, hasBlocks: Boolean, onWifi: Boolean): Boolean =
        !vpnActive && hasBlocks && onWifi
}

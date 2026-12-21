/*
 * From Shizuku-Next (https://github.com/rushiranpise/Shizuku-Next, commit 7e3b365bdfaf87d5b8911cccc4555961782bebed), which
 * continues Shizuku (https://github.com/RikkaApps/Shizuku). Apache License 2.0; see THIRD_PARTY_NOTICES.md.
 * Changed for Tirgum: the package; two unused parts removed.
 */
package app.tirgumlive.adb

open class AdbException : Exception {

    constructor(message: String, cause: Throwable?) : super(message, cause)
    constructor(message: String) : super(message)
    constructor(cause: Throwable) : super(cause)
    constructor()
}

class AdbInvalidPairingCodeException : AdbException()

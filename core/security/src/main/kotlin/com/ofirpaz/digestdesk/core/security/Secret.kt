package com.ofirpaz.digestdesk.core.security

/**
 * A sensitive string such as a token or API key.
 *
 * It prints as `Secret(***)`, so logging it, putting it in an error message or showing it in a debugger's
 * string view can't leak it. The only way to read it is the explicit [reveal] call.
 */
public class Secret(private val value: String) {
    public fun reveal(): String = value

    override fun toString(): String = "Secret(***)"
    override fun equals(other: Any?): Boolean = other is Secret && other.value == value
    override fun hashCode(): Int = value.hashCode()
}

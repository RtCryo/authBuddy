package com.homebuddy.auth.session;

/**
 * The decision about a request with a credential. A value instead of an exception, because a
 * refusal may have to keep what it wrote: a refused exchange uses up its code.
 */
sealed interface Outcome<T> {

    record Granted<T>(T value) implements Outcome<T> {}

    /** The credential is missing, unknown, used, or its sign-in has ended. */
    record Refused<T>() implements Outcome<T> {}

    /** The credential belongs to another host than the one the request came from. */
    record OtherHost<T>() implements Outcome<T> {}
}

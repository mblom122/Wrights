package com.wrights.gametest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Stands in for the game's annotation of the same name, which 26.1 no longer has. The tests in {@code src/main} are
 * written with the old one, and Stonecutter changes the import. {@link WrightsGameTestsSetup} registers them.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface GameTest {
    String template();

    int timeoutTicks() default 100;

    String batch() default "defaultBatch";

    boolean required() default true;

    long setupTicks() default 0L;
}

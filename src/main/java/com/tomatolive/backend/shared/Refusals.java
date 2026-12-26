package com.tomatolive.backend.shared;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Says in the API docs why an endpoint may refuse a request. Each entry is
 * "status CODE: reason".
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Refusals {

	String[] value() default {};

	/** Adds the refusals most endpoints share: invalid fields, token, role and rate limit. */
	boolean withUsual() default true;

}

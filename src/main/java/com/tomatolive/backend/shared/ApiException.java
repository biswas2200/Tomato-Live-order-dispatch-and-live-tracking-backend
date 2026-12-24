package com.tomatolive.backend.shared;

import java.time.Duration;
import java.util.Map;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** A refusal the caller should see, with a stable code for programs to check. */
@Getter
public class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String code;
	private final transient Map<String, String> errors;
	/** How long to wait before trying again, or null. */
	private final Duration retryAfter;

	public ApiException(HttpStatus status, String code, String detail) {
		this(status, code, detail, Map.of(), null);
	}

	private ApiException(HttpStatus status, String code, String detail, Map<String, String> errors,
			Duration retryAfter) {
		super(detail);
		this.status = status;
		this.code = code;
		this.errors = errors;
		this.retryAfter = retryAfter;
	}

	/** The request clashes with the current state. */
	public static ApiException conflict(String code, String detail) {
		return new ApiException(HttpStatus.CONFLICT, code, detail);
	}

	/** The thing does not exist, or the caller may not know that it does. */
	public static ApiException notFound(String code, String detail) {
		return new ApiException(HttpStatus.NOT_FOUND, code, detail);
	}

	/** The caller is known but not allowed. */
	public static ApiException forbidden(String detail) {
		return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", detail);
	}

	/** One field of the request is not acceptable. */
	public static ApiException invalid(String field, String problem) {
		return new ApiException(HttpStatus.BAD_REQUEST, ApiErrorHandler.VALIDATION_FAILED,
				"The request has invalid fields.", Map.of(field, problem), null);
	}

	/** The caller asks too often, and should wait this long. */
	public static ApiException tooMany(String code, String detail, Duration wait) {
		return new ApiException(HttpStatus.TOO_MANY_REQUESTS, code, detail, Map.of(), wait);
	}

}

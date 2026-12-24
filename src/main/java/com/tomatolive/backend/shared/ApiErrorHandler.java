package com.tomatolive.backend.shared;

import java.util.Map;
import java.util.TreeMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every failure into one format: RFC 9457 ProblemDetail plus a "code". */
@Slf4j
@RestControllerAdvice
class ApiErrorHandler extends ResponseEntityExceptionHandler {

	static final String VALIDATION_FAILED = "VALIDATION_FAILED";

	@ExceptionHandler
	ResponseEntity<ProblemDetail> onApiException(ApiException e) {
		ResponseEntity<ProblemDetail> answer = problem(e.getStatus(), e.getCode(), e.getMessage(), e.getErrors());
		if (e.getRetryAfter() == null) {
			return answer;
		}
		// Whole seconds, rounded up, so that nobody comes back too early.
		return ResponseEntity.status(answer.getStatusCode())
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfter().plusNanos(999_999_999).toSeconds()))
				.body(answer.getBody());
	}

	@ExceptionHandler
	ResponseEntity<ProblemDetail> onMissingOrBadToken(AuthenticationException e) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
				.body(body(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "A valid token is required.", Map.of()));
	}

	@ExceptionHandler
	ResponseEntity<ProblemDetail> onAccessDenied(AccessDeniedException e) {
		return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Your role does not allow this.", Map.of());
	}

	@ExceptionHandler
	ResponseEntity<ProblemDetail> onUnexpected(Exception e) {
		log.error("Unexpected failure", e);
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Something went wrong on our side.", Map.of());
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> errors = new TreeMap<>();
		e.getBindingResult().getFieldErrors()
				.forEach(field -> errors.putIfAbsent(field.getField(), field.getDefaultMessage()));
		e.getBindingResult().getGlobalErrors()
				.forEach(global -> errors.putIfAbsent("request", global.getDefaultMessage()));
		return ResponseEntity.badRequest()
				.body(body(status, VALIDATION_FAILED, "The request has invalid fields.", errors));
	}

	/** Failures Spring itself detects, such as unreadable JSON or an unknown path. */
	@Override
	protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers, HttpStatusCode status,
			WebRequest request) {
		if (body instanceof ProblemDetail problem) {
			HttpStatus known = HttpStatus.resolve(status.value());
			problem.setProperty("code", known == null ? "ERROR" : known.name());
		}
		return super.createResponseEntity(body, headers, status, request);
	}

	private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String code, String detail,
			Map<String, String> errors) {
		return ResponseEntity.status(status).body(body(status, code, detail, errors));
	}

	private static ProblemDetail body(HttpStatusCode status, String code, String detail, Map<String, String> errors) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		if (!errors.isEmpty()) {
			problem.setProperty("errors", errors);
		}
		return problem;
	}

}

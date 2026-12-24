package com.tomatolive.backend.shared;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Refuses large bodies, so that a stranger cannot fill the memory. The largest real order is far smaller. */
@RequiredArgsConstructor
class BodyLimitFilter extends OncePerRequestFilter {

	private static final int MOST_BYTES = 256 * 1024;

	private final HandlerExceptionResolver errors;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (request.getContentLengthLong() > MOST_BYTES) {
			errors.resolveException(request, response, null, tooLarge());
			return;
		}
		// A chunked request does not announce its size, so its bytes are counted while they are read.
		chain.doFilter(request.getContentLengthLong() < 0 ? new CountedRequest(request) : request, response);
	}

	private static ApiException tooLarge() {
		return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "BODY_TOO_LARGE",
				"The body may have at most " + MOST_BYTES + " bytes.");
	}

	private static final class CountedRequest extends HttpServletRequestWrapper {

		private ServletInputStream counted;

		CountedRequest(HttpServletRequest request) {
			super(request);
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			if (counted == null) {
				counted = new CountedStream(super.getInputStream());
			}
			return counted;
		}

	}

	@RequiredArgsConstructor
	private static final class CountedStream extends ServletInputStream {

		private final ServletInputStream source;
		private long count;

		@Override
		public int read() throws IOException {
			int value = source.read();
			add(value < 0 ? 0 : 1);
			return value;
		}

		@Override
		public int read(byte[] target, int offset, int length) throws IOException {
			int read = source.read(target, offset, length);
			add(Math.max(read, 0));
			return read;
		}

		private void add(int bytes) {
			count += bytes;
			if (count > MOST_BYTES) {
				throw tooLarge();
			}
		}

		@Override
		public boolean isFinished() {
			return source.isFinished();
		}

		@Override
		public boolean isReady() {
			return source.isReady();
		}

		@Override
		public void setReadListener(ReadListener listener) {
			source.setReadListener(listener);
		}

	}

}

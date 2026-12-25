package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.shared.RateLimitProperties.Limit;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The language model behind support answers. Any provider with the usual
 * "chat/completions" interface works. Without an address, a name and a key,
 * only the fixed sentences are used.
 *
 * @param url     the address up to and without "/chat/completions"
 * @param timeout the longest time for one question, over all calls
 * @param pause   how long to use only fixed sentences after the provider failed
 * @param cacheFor  how long an answer is remembered
 * @param cacheSize the most answers remembered
 * @param perPerson how many questions of one person may reach the model
 * @param thinking  whether the model may think before it writes. Empty leaves it to the provider
 */
@ConfigurationProperties("support.model")
record ModelProperties(String url, String name, String key, @DefaultValue("8s") Duration timeout,
		@DefaultValue("1m") Duration pause, @DefaultValue("10m") Duration cacheFor,
		@DefaultValue("1000") int cacheSize, Limit perPerson, Boolean thinking) {

	boolean isComplete() {
		return isSet(url) && isSet(name) && isSet(key);
	}

	private static boolean isSet(String value) {
		return value != null && !value.isBlank();
	}

	@Override
	public String toString() {
		return "ModelProperties[url=" + url + ", name=" + name + ", key=hidden]";
	}

}

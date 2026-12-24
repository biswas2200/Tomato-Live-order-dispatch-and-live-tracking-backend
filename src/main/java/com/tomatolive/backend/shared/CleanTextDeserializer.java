package com.tomatolive.backend.shared;

import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.jdk.StringDeserializer;

/** Refuses text with the NUL character in every request, because PostgreSQL cannot store it. */
@JacksonComponent
class CleanTextDeserializer extends ValueDeserializer<String> {

	@Override
	public String deserialize(JsonParser parser, DeserializationContext context) {
		String text = StringDeserializer.instance.deserialize(parser, context);
		if (text != null && text.indexOf('\0') >= 0) {
			return context.reportInputMismatch(String.class, "Text must not contain the NUL character");
		}
		return text;
	}

}

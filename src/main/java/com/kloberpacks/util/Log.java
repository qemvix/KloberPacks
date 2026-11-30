package com.kloberpacks.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Central logger so every KloberPacks class reports under one name. */
public final class Log {
	private static final Logger LOGGER = LoggerFactory.getLogger("KloberPacks");

	private Log() {
	}

	public static Logger get() {
		return LOGGER;
	}
}

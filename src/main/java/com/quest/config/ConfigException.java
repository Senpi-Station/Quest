package com.quest.config;

/** Thrown when a YAML file is structurally invalid or contains an illegal value. */
public class ConfigException extends RuntimeException {

    public ConfigException(String message) {
        super(message);
    }

    public ConfigException(String message, Throwable cause) {
        super(message, cause);
    }
}

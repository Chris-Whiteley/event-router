package io.github.chriswhiteley.eventrouter.micronaut;

import io.micronaut.context.annotation.ConfigurationProperties;

@SuppressWarnings("LombokGetterMayBeUsed")
@ConfigurationProperties("event-router.service")
public class EventRouterServiceConfiguration {

    private String id;
    private String domain;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = requireNonBlank(id, "event-router.service.id");
    }

    public String getDomain() {
        return domain;
    }

    public void setDomain(String domain) {
        this.domain = requireNonBlank(domain, "event-router.service.domain");
    }

    private static String requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(propertyName + " must not be blank");
        }
        return value;
    }
}

package io.github.chriswhiteley.eventrouter.micronaut;

import io.github.chriswhiteley.eventrouter.BeanSupplier;
import io.github.chriswhiteley.eventrouter.RemoteServiceEvent;
import io.github.chriswhiteley.messaging.Producer;
import io.micronaut.context.BeanContext;
import jakarta.inject.Singleton;

import java.util.Collection;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Singleton
public class MicronautBeanSupplier implements BeanSupplier {

    private final BeanContext beanContext;
    private final Producer<RemoteServiceEvent> producer;

    public MicronautBeanSupplier(BeanContext beanContext, Producer<RemoteServiceEvent> producer) {
        this.beanContext = beanContext;
        this.producer = producer;
    }

    @Override
    public Collection<Object> getAllBeans() {

        return beanContext.getAllBeanDefinitions()
                .stream()
                .map(beanDefinition -> beanDefinition.getBeanType())
                .filter(beanType -> !beanType.getPackageName().startsWith("io.micronaut"))
                .distinct()
                .flatMap(this::resolveBean)
                .collect(Collectors.toList());

    }

    private Stream<Object> resolveBean(Class<?> beanType) {
        try {
            return Stream.of(beanContext.getBean(beanType));
        } catch (RuntimeException ignored) {
            return Stream.empty();
        }
    }

}

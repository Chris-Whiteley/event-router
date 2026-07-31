package io.github.chriswhiteley.eventrouter.micronaut;

import io.github.chriswhiteley.eventrouter.BeanSupplier;
import io.github.chriswhiteley.eventrouter.EventHandler;
import io.github.chriswhiteley.eventrouter.RemoteServiceEvent;
import io.github.chriswhiteley.messaging.Producer;
import io.micronaut.context.BeanContext;
import jakarta.inject.Singleton;

import java.util.Collection;
import java.util.Arrays;
import java.util.stream.Collectors;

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
                .filter(beanType -> Arrays.stream(beanType.getMethods())
                        .anyMatch(method -> method.isAnnotationPresent(EventHandler.class)))
                .map(beanContext::getBean)
                .collect(Collectors.toList());

    }

}

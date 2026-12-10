/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishtiplatform.rupaka;

import com.ash.drishtiplatform.framework.server.DrishtiApplication;
import org.springframework.boot.SpringBootConfiguration;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleExecutorsImpl;
import com.ash.drishtiplatform.api.extension.Extensions;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * The application the module's Spring tests start: the framework's own ({@link DrishtiApplication}) with this module switched on, as the module host
 * switches it on from its manifest ({@code java.spring}). A {@code @SpringBootTest} of this module finds it by searching its packages upwards.
 */
@SpringBootConfiguration
@Import({DrishtiApplication.class, RupakaAutoConfiguration.class})
public class RupakaTestApplication {

    /** The module's named, bounded executors, which the module host makes for a module it loads ({@code ModuleWiring}). */
    @Bean(destroyMethod = "close")
    ModuleExecutorsImpl drishtiModuleExecutors() {
        return new ModuleExecutorsImpl("rupaka");
    }

    /**
     * What the module host does for a module it loads: the module's objects, under each interface of the platform they implement, become
     * extensions, which the platform's facades ({@code ProductPorts}) and its collectors reach. Taken back when the context closes, so a later context in the
     * same JVM never reaches this one's objects.
     */
    @Bean
    RupakaPorts rupakaPorts(ApplicationContext ctx) {
        return new RupakaPorts(ctx);
    }

    static final class RupakaPorts implements SmartInitializingSingleton, DisposableBean {
        private final ApplicationContext ctx;
        private final List<Runnable> taken = new ArrayList<>();

        RupakaPorts(ApplicationContext ctx) {
            this.ctx = ctx;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public void afterSingletonsInstantiated() {
            for (String name : ctx.getBeanDefinitionNames()) {
                if (!ctx.isSingleton(name)) {
                    continue;
                }
                Object bean = ctx.getBean(name);
                if (!bean.getClass().getName().startsWith("com.ash.drishtiplatform.rupaka.")) {   // a lambda of the module is named after the class that made it
                    continue;
                }
                for (Class<?> port : platformInterfaces(bean.getClass())) {
                    taken.add(Extensions.add((Class) port, "rupaka", bean));
                }
            }
        }

        /** The interfaces of the platform (the kernel API and the framework) a class implements, directly or through its parents. */
        private static java.util.Set<Class<?>> platformInterfaces(Class<?> type) {
            java.util.Set<Class<?>> out = new java.util.LinkedHashSet<>();
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                collect(c, out);
            }
            return out;
        }

        private static void collect(Class<?> c, java.util.Set<Class<?>> out) {
            for (Class<?> i : c.getInterfaces()) {
                if (i.getName().startsWith("com.ash.drishtiplatform.") && !i.getName().startsWith("com.ash.drishtiplatform.rupaka.")) {
                    out.add(i);
                }
                collect(i, out);
            }
        }

        @Override
        public void destroy() {
            taken.forEach(Runnable::run);
        }
    }
}

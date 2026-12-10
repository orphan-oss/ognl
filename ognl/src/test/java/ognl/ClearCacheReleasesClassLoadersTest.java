/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ognl;

import org.junit.jupiter.api.Test;

import java.beans.Introspector;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClearCacheReleasesClassLoadersTest {

    private static final int LOADERS = 50;

    public static class Bean {
        private String name = "bean";

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String describe(String s) {
            return s;
        }

        public List<String> getItems() {
            List<String> items = new ArrayList<>();
            items.add("a");
            return items;
        }
    }

    private static final class ThrowAwayLoader extends ClassLoader {
        ThrowAwayLoader() {
            super(ClassLoader.getPlatformClassLoader());
        }

        Class<?> define(byte[] bytes) {
            return defineClass(Bean.class.getName(), bytes, 0, bytes.length);
        }
    }

    @Test
    void clearCacheReleasesEveryClassLoaderOgnlSaw() throws Exception {
        List<WeakReference<ClassLoader>> loaders = evaluateInThrowAwayLoaders();

        // The JDK keeps property descriptors in its own soft cache, which OGNL does not own
        Introspector.flushCaches();
        collectGarbage();
        assertTrue(held(loaders) > 0, "OGNL's caches should still hold the loaders before clearCache()");

        OgnlRuntime.clearCache();
        assertEquals(0, awaitReleased(loaders, Duration.ofSeconds(5)));
    }

    private List<WeakReference<ClassLoader>> evaluateInThrowAwayLoaders() throws Exception {
        byte[] beanBytes = beanBytes();
        List<WeakReference<ClassLoader>> loaders = new ArrayList<>();
        for (int i = 0; i < LOADERS; i++) {
            ThrowAwayLoader loader = new ThrowAwayLoader();
            Object bean = loader.define(beanBytes).getDeclaredConstructor().newInstance();
            OgnlContext context = Ognl.createDefaultContext(bean, new DefaultMemberAccess(false));
            Ognl.getValue("name", context, bean);
            Ognl.setValue("name", context, bean, "x");
            Ognl.getValue("describe('y')", context, bean);
            Ognl.getValue("items[0]", context, bean);
            loaders.add(new WeakReference<>(loader));
        }
        return loaders;
    }

    private byte[] beanBytes() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("ClearCacheReleasesClassLoadersTest$Bean.class")) {
            assertNotNull(in);
            return in.readAllBytes();
        }
    }

    private static void collectGarbage() throws InterruptedException {
        for (int i = 0; i < 3; i++) {
            System.gc();
            Thread.sleep(50);
        }
    }

    private static long awaitReleased(List<WeakReference<ClassLoader>> loaders, Duration timeout)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        long held = held(loaders);
        while (held > 0 && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(50);
            held = held(loaders);
        }
        return held;
    }

    private static long held(List<WeakReference<ClassLoader>> loaders) {
        return loaders.stream().filter(loader -> loader.get() != null).count();
    }
}

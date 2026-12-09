package ee.ioc.cs.vsle.synthesize;

/*-
 * #%L
 * CoCoViLa
 * %%
 * Copyright (C) 2003 - 2017 Institute of Cybernetics at Tallinn University of Technology
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ee.ioc.cs.vsle.ccl.CCL;
import ee.ioc.cs.vsle.ccl.PackageClassLoader;
import ee.ioc.cs.vsle.ccl.RunnerClassLoader;
import ee.ioc.cs.vsle.editor.RuntimeProperties;
import ee.ioc.cs.vsle.editor.SchemeContainer;
import ee.ioc.cs.vsle.editor.SchemeLoader;
import ee.ioc.cs.vsle.editor.SpecGenFactory;
import ee.ioc.cs.vsle.packageparse.PackageXmlProcessor;
import ee.ioc.cs.vsle.parser.ParsedSpecificationContext;
import ee.ioc.cs.vsle.parser.SpecParserUtil;
import ee.ioc.cs.vsle.parser.SpecificationLoader;
import ee.ioc.cs.vsle.table.TableManager;
import ee.ioc.cs.vsle.util.FileFuncs.MemoryStorage;
import ee.ioc.cs.vsle.vclass.GObj;
import ee.ioc.cs.vsle.vclass.Scheme;
import ee.ioc.cs.vsle.vclass.VPackage;

/**
 * Drives the synthesis pipeline the way {@code ProgramRunner} does, minus the GUI:
 * specification -> parsing -> planning -> code generation -> in-process ecj
 * compilation -> execution of the generated {@code compute} method.
 */
final class SynthesizedProgram {

    static {
        // The editor sets this from config.xml at startup (RuntimeProperties.init());
        // an empty user classpath leaves the JDK and CoCoViLa's own classpath,
        // and keeps the tests independent of any local configuration.
        RuntimeProperties.setCompilationClasspath("");
    }

    private final String mainClassName;
    private final MemoryStorage storage;
    /** Problems reported while loading the package; loading continues as when the user confirms it. */
    final List<String> packageProblems;
    private final ClassLoaderFactory loaders;
    private final Scheme scheme;

    private Class<?> mainClass;
    private Object instance;

    private SynthesizedProgram(String mainClassName, MemoryStorage storage,
                               List<String> packageProblems, ClassLoaderFactory loaders, Scheme scheme) {
        this.mainClassName = mainClassName;
        this.storage = storage;
        this.packageProblems = packageProblems;
        this.loaders = loaders;
        this.scheme = scheme;
    }

    /**
     * Synthesizes a program from a root specification whose component classes
     * are Java sources in {@code packageDir}.
     */
    static SynthesizedProgram fromSpec(final File packageDir, String rootSpec, boolean computeAll) {
        SpecificationLoader loader = new SpecificationLoader(packageDir.getAbsolutePath() + File.separator, null);
        String mainClassName = loader.loadSpecification(rootSpec).getName();
        ParsedSpecificationContext context = new ParsedSpecificationContext(
                rootSpec, new ClassList(loader.getLoadedSpecifications()), mainClassName);

        String source = Synthesizer.makeProgramText(context, computeAll, null);
        MemoryStorage storage = new MemoryStorage();
        Synthesizer.makeProgram(source, context.classList, mainClassName, packageDir.getAbsolutePath(), storage);

        return new SynthesizedProgram(mainClassName, storage, Collections.<String>emptyList(), new ClassLoaderFactory() {
            @Override
            public RunnerClassLoader create(MemoryStorage storage) {
                return new RunnerClassLoader(storage, new PackageClassLoader(packageDir));
            }
        }, null);
    }

    /**
     * Synthesizes a program from a scheme file, loading the package from its
     * XML descriptor and generating the specification from the scheme, as the
     * Scheme Editor does.
     */
    static SynthesizedProgram fromScheme(File packageXml, File schemeFile, boolean computeAll) {
        final List<String> packageProblems = new ArrayList<String>();
        final VPackage pkg = new PackageXmlProcessor(packageXml) {
            @Override
            protected void checkProblems(String errorMessage) {
                // The editor lists the problems and asks whether to load the package anyway.
                packageProblems.addAll(collector.getMessages());
            }
        }.parse();
        if (pkg == null) {
            throw new IllegalStateException("Unable to load package " + packageXml + ": " + packageProblems);
        }

        SchemeContainer container = new SchemeContainer(pkg, pkg.getDir());
        SchemeLoader schemeLoader = new SchemeLoader(pkg);
        if (!schemeLoader.load(schemeFile)) {
            throw new IllegalStateException("Unable to load scheme " + schemeFile + ": "
                    + schemeLoader.getDiagnostics().getMessages());
        }
        Scheme scheme = schemeLoader.getScheme(container);
        container.setScheme(scheme);

        TableManager.updateTables(pkg);

        String spec = SpecGenFactory.getInstance().getCurrentSpecGen()
                .generateSpec(scheme, container.getSchemeName());

        Set<String> schemeObjects = new HashSet<String>();
        for (GObj obj : scheme.getObjectList()) {
            schemeObjects.add(obj.getName());
        }

        ParsedSpecificationContext context = SpecParserUtil.parseFromString(spec, pkg, schemeObjects);
        String source = Synthesizer.makeProgramText(context, computeAll, null);
        MemoryStorage storage = new MemoryStorage();
        Synthesizer.makeProgram(source, context.classList, context.mainClassName, pkg.getDir(), storage, pkg);

        return new SynthesizedProgram(context.mainClassName, storage, packageProblems, new ClassLoaderFactory() {
            @Override
            public RunnerClassLoader create(MemoryStorage storage) {
                return (RunnerClassLoader) pkg.newRunnerClassLoader(storage);
            }
        }, scheme);
    }

    /**
     * Compiles the generated sources with ecj and loads the main class without
     * initializing it, so no component code runs.
     */
    SynthesizedProgram compile() throws Exception {
        RunnerClassLoader classLoader = loaders.create(storage);
        Class<?> programContext = classLoader.loadClass(CCL.PROGRAM_CONTEXT);
        programContext.getMethod("setScheme", ee.ioc.cs.vsle.api.Scheme.class).invoke(null, scheme);
        mainClass = classLoader.loadClass(mainClassName);
        return this;
    }

    /**
     * Compiles the program (if not compiled yet), instantiates it and invokes the
     * generated {@code compute} method; exceptions thrown by the program are rethrown unwrapped.
     */
    SynthesizedProgram run(Object... inputs) throws Throwable {
        if (mainClass == null) {
            compile();
        }
        instance = mainClass.getDeclaredConstructor().newInstance();
        try {
            instance.getClass().getMethod("compute", Object[].class).invoke(instance, new Object[] { inputs });
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        return this;
    }

    /**
     * Reads a value from the program instance by a dotted path, e.g. {@code "adder.sum"}.
     */
    Object get(String path) throws Exception {
        if (instance == null) {
            throw new IllegalStateException("Program has not been run");
        }
        Object current = instance;
        for (String name : path.split("\\.")) {
            Field field = findField(current.getClass(), name);
            field.setAccessible(true);
            current = field.get(current);
        }
        return current;
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException e) {
                // look in the superclass
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private interface ClassLoaderFactory {
        RunnerClassLoader create(MemoryStorage storage);
    }
}

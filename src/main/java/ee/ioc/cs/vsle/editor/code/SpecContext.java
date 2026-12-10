package ee.ioc.cs.vsle.editor.code;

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
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

import ee.ioc.cs.vsle.parser.JavaFileSourceProvider;
import ee.ioc.cs.vsle.parser.PackageSpecSourceProvider;
import ee.ioc.cs.vsle.parser.SpecificationLoader;
import ee.ioc.cs.vsle.parser.SpecificationSourceProvider;
import ee.ioc.cs.vsle.vclass.ClassField;
import ee.ioc.cs.vsle.vclass.GObj;
import ee.ioc.cs.vsle.vclass.PackageClass;
import ee.ioc.cs.vsle.vclass.Scheme;
import ee.ioc.cs.vsle.vclass.VPackage;

/**
 * What the text in an editor can refer to: the component specifications of a package
 * directory and, for text that extends a scheme or an object, the variables that are in
 * scope without being declared in the text. Immutable, so the background checker can use it.
 */
public final class SpecContext {

    private final File dir;
    private final VPackage pkg;
    private final SpecificationSourceProvider sources;
    private final Map<String, String> variables;

    private SpecContext( File dir, VPackage pkg, SpecificationSourceProvider sources, Map<String, String> variables ) {
        this.dir = dir;
        this.pkg = pkg;
        this.sources = sources;
        this.variables = variables;
    }

    /** The classes of a loaded package, including those whose source lies outside its directory. */
    public static SpecContext forPackage( VPackage pkg ) {
        return new SpecContext( new File( pkg.getDir() ), pkg, new PackageSpecSourceProvider( pkg ),
                Collections.emptyMap() );
    }

    /** The Java sources in a directory, for a file opened without its package. */
    public static SpecContext forDirectory( File dir ) {
        String basePath = dir.getAbsolutePath() + File.separator;
        return new SpecContext( dir.getAbsoluteFile(), null, new JavaFileSourceProvider( basePath ),
                Collections.emptyMap() );
    }

    /**
     * The objects of a scheme are variables in its extended specification. The fields of the
     * scheme's superclass object are in scope without a prefix.
     */
    public static SpecContext forScheme( Scheme scheme ) {
        Map<String, String> variables = new LinkedHashMap<>();
        for ( GObj obj : scheme.getObjectList() ) {
            if ( obj.isSuperClass() ) {
                addFields( variables, obj );
            } else {
                variables.put( obj.getName(), obj.getClassName() );
            }
        }
        return forPackage( scheme.getPackage() ).withVariables( variables );
    }

    /** The fields of an object are variables in its extended specification. */
    public static SpecContext forObject( VPackage pkg, GObj obj ) {
        Map<String, String> variables = new LinkedHashMap<>();
        addFields( variables, obj );
        return forPackage( pkg ).withVariables( variables );
    }

    /** All the variables of the object's specification, not only those its properties show. */
    private static void addFields( Map<String, String> variables, GObj obj ) {
        for ( ClassField field : obj.getSpecFields() ) {
            if ( SpecCompletions.isVariable( field ) ) {
                variables.put( field.getName(), SpecCompletions.typeOf( field ) );
            }
        }
    }

    /**
     * The same package for the source of one of its classes, whose variables are its own
     * declarations rather than those of a scheme or an object.
     */
    public SpecContext withoutVariables() {
        return variables.isEmpty() ? this : withVariables( Map.of() );
    }

    SpecContext withVariables( Map<String, String> vars ) {
        return new SpecContext( dir, pkg, sources, Collections.unmodifiableMap( new LinkedHashMap<>( vars ) ) );
    }

    /** A fresh loader: loaders cache what they load, so use one per check or completion. */
    public SpecificationLoader newLoader() {
        return new SpecificationLoader( sources, null );
    }

    /** Variables in scope that the text does not declare, by name, with their types. */
    public Map<String, String> getVariables() {
        return variables;
    }

    /** The names of the classes that can be used as types: the Java sources of the package. */
    public SortedSet<String> getTypeNames() {
        SortedSet<String> names = new TreeSet<>();
        File[] sourceFiles = dir.listFiles( ( d, name ) -> name.endsWith( ".java" ) );
        if ( sourceFiles != null ) {
            for ( File f : sourceFiles ) {
                names.add( f.getName().substring( 0, f.getName().length() - ".java".length() ) );
            }
        }
        if ( pkg != null ) {
            for ( PackageClass pc : pkg.getClasses() ) {
                if ( getSourceFile( pc.getName() ) != null ) {
                    names.add( pc.getName() );
                }
            }
        }
        return names;
    }

    /**
     * Whether the package applies to the text of the file: the file is in the directory of
     * the package, or it is the source of one of its classes.
     */
    public boolean isSourceOf( File file ) {
        File target = canonical( file );
        if ( canonical( dir ).equals( target.getParentFile() ) ) {
            return true;
        }
        if ( pkg != null ) {
            for ( PackageClass pc : pkg.getClasses() ) {
                String source = pc.getInfo().getSource();
                if ( source != null && canonical( new File( dir, source ) ).equals( target ) ) {
                    return true;
                }
            }
        }
        return false;
    }

    static File canonical( File file ) {
        try {
            return file.getCanonicalFile();
        } catch ( IOException e ) {
            return file.getAbsoluteFile();
        }
    }

    /** The directory of the package, where its classes and libraries are. */
    File getDir() {
        return dir;
    }

    /** The source file of a class, or null if the package has none. */
    public File getSourceFile( String className ) {
        if ( className == null || className.isEmpty() || !className.matches( "[\\p{L}_$][\\p{L}\\p{N}_$]*" ) ) {
            return null;
        }
        File file = null;
        if ( pkg != null ) {
            PackageClass pc = pkg.getClass( className );
            if ( pc != null && pc.getInfo().getSource() != null ) {
                file = new File( dir, pc.getInfo().getSource() );
            }
        }
        if ( file == null ) {
            file = new File( dir, className + ".java" );
        }
        return file.isFile() ? file : null;
    }
}

package ee.ioc.cs.vsle.editor;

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

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

import ee.ioc.cs.vsle.factoryStorage.*;
import ee.ioc.cs.vsle.synthesize.*;
import ee.ioc.cs.vsle.util.*;
import ee.ioc.cs.vsle.vclass.*;
import static ee.ioc.cs.vsle.util.TypeUtil.*;

/**
 * Created by IntelliJ IDEA.
 * User: Ando
 * Date: 3.05.2004
 * Time: 17:53:32
 */
public class SpecGenerator implements ISpecGenerator {
	
	private static final String OFFSET1 = CodeGenerator.OT_TAB;
	private static final String OFFSET2 = OFFSET1 + OFFSET1;
	private static final String OFFSET3 = OFFSET2 + OFFSET1;

	private static final Pattern DECIMAL = Pattern.compile( "[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?" );
	private static final Pattern INTEGER = Pattern.compile( "[+-]?\\d+" );
	/**
	 * An integer with a leading zero is octal, and the suffix would change its
	 * value: 010 is 8 but 010F is 10, and 037777777777 is -1 but
	 * 037777777777L is 4294967295.
	 */
	private static final Pattern OCTAL = Pattern.compile( "[+-]?0\\d+" );
	
	private SpecGenerator() {
		// use the factory to get instances
	}
	
	@Override
	public String generateSpec(Scheme scheme, String className) {
	    StringBuilder goalAxiom = null;
	    StringBuilder inputs = null;
	    
    	ObjectList objects = scheme.getObjectList();
    	ConnectionList relations = scheme.getConnectionList();

    	GObj superClass = scheme.getSuperClass();
    	
    	StringBuilder s = new StringBuilder();
		
		// construct class and spec declarations
		s.append("public class " ).append( className);
		if (superClass != null) {
			s.append(" extends ");
			s.append(superClass.getClassName());
		}
		s.append(" {\n").append( OFFSET1 ).append("/*@ specification ").append(className);
		
		if (superClass != null) {
			s.append(" super ");
			s.append(superClass.getClassName());
		}
		s.append(" {\n");

		Hashtable<String, List<String>> multiRels = new Hashtable<String, List<String>>();
		
		GObj obj;
		for (int i = 0; i < objects.size(); i++) {
			obj = objects.get(i);

			if (!obj.isSuperClass()) {
				s.append( OFFSET2 ).append( ( obj.isStatic() ? "static " : "" ) 
						).append( obj.getClassName() ).append( " " ).append( obj.getName() ).append( ";\n");
			}

			for ( ClassField field : obj.getFields() ) {
			    
			    if( field.isGoal() || field.isInput() ) {
			        
			        String var = "";
                    if (!obj.isSuperClass()) {
                        var += obj.getName() + ".";
                    }
                    var += field.getName() ;
                    
                    if( field.isGoal() ) {
                    	if( goalAxiom == null ) {
                    		goalAxiom = new StringBuilder( "-> " ).append( var );
                    	} else {
                    		goalAxiom.append( ", " ).append( var );
                    	}

                    	continue;
                    }
                    
                    if( inputs == null ) {
                    	inputs = new StringBuilder( var );
                	} else {
                		inputs.append( ", " ).append( var );
                	}
			    }
			    
				if ( field.getValue() != null 
				        /* the value of a hidden field should be ignored, 
				         * consider the case when a value is propagated from the 
				         * executed program and user has no chance to clear it from the GUI */
				        && !field.isHidden()) {
					appendSpecFieldLHS(obj, field, s);

					if (field.getType().equals(TYPE_STRING)) {
						s.append("\"" ).append( field.getValue() ).append( "\";\n");
					} else if (field.isPrimitiveArray()) {
						s.append("{");
						String[] split = field.getValue().split( TypeUtil.ARRAY_TOKEN );
						for (int k = 0; k < split.length; k++) {
							if (k == 0) {
								s.append(literal(field.arrayType(), split[k]));
							} else
								s.append(", " ).append( literal(field.arrayType(), split[k]));
						}
						s.append("};\n");
						
					} else if (field.isPrimOrStringArray()) {
						s.append("{");
						String[] split = field.getValue().split( TypeUtil.ARRAY_TOKEN );
						for (int k = 0; k < split.length; k++) {
							if (k == 0) {
								s.append("\"" ).append( split[k] ).append( "\"");
							} else
								s.append(", \"" ).append( split[k] ).append( "\"");
						}
						s.append("};\n");
					} else {
						s.append(literal(field.getType(), field.getValue()) ).append( ";\n");
					}
				}
			}
			
			//not connected multiport is an empty array and can be used in computations
			for(Port port : obj.getPortList()) {
			    if(port.isMulti()) {
			        String multiport = ( port.getObject().isSuperClass() ? ""
	                        : port.getObject().getName() + "." ) + port.getName();
			        multiRels.put( multiport, new ArrayList<String>() );
			    }
			        
			}
			
			//generate scheme specification, this will overwrite previously generated specs
			if(obj instanceof SchemeObj) {
			    generateSpecFromSchemeFile( 
			            obj.getClassName(),
			            obj.getClassName(), 
			            scheme.getContainer().getPackage(), 
			            scheme.getContainer().getWorkDir() );
			}
		}
		
		for (Connection rel : relations) {
			if (rel.getEndPort().getName().equals("any")) {
				s.append(
						OFFSET2 ).append( rel.getEndPort().getObject().getName() ).append( "." ).append( rel.getBeginPort().getName()
						).append( " = " ).append( rel.getBeginPort().getObject().getName() ).append( "."
						).append( rel.getBeginPort().getName() ).append( ";\n");
				
			}  else if  (rel.getBeginPort().getName().equals("any")) {
				s.append(
						OFFSET2 ).append( rel.getEndPort().getObject().getName() ).append( "." ).append( rel.getEndPort().getName()
						).append( " = " ).append( rel.getBeginPort().getObject().getName() ).append( "."
						).append( rel.getEndPort().getName() ).append( ";\n");

			} else if( rel.getBeginPort().isMulti() || rel.getEndPort().isMulti() ) {
      
        Port multi = rel.getBeginPort().isMulti() ? rel.getBeginPort() : rel.getEndPort();
        Port simple = !rel.getBeginPort().isMulti() ? rel.getBeginPort() : rel.getEndPort();
      
        String multiport = ( multi.getObject().isSuperClass() 
                             ? ""
                             : multi.getObject().getName() + "." )
                           + multi.getName();
        String port = TypeUtil.TYPE_THIS.equalsIgnoreCase( simple.getName() )
                        ? simple.getObject().getName()
                        : (( simple.getObject().isSuperClass() 
                            ? ""
                            : simple.getObject().getName() + "." ) 
                           + simple.getName());
        List<String> list = multiRels.get( multiport );
        if( list == null ) {
          list = new ArrayList<String>(); 
          multiRels.put( multiport, list );
          } 
        list.add( port );
      } else {
        String startObjName = 
            TypeUtil.TYPE_THIS.equalsIgnoreCase( rel.getBeginPort().getName() ) 
              ? rel.getBeginPort().getObject().getName()
              : ( rel.getBeginPort().getObject().isSuperClass() ) 
                  ? rel.getBeginPort().getName()
                  : rel.getBeginPort().getObject().getName() + "." + rel.getBeginPort().getName();
                  
        String endObjName = 
            TypeUtil.TYPE_THIS.equalsIgnoreCase( rel.getEndPort().getName() ) 
              ? rel.getEndPort().getObject().getName()
              : ( rel.getEndPort().getObject().isSuperClass() )
                  ? rel.getEndPort().getName()
                  : rel.getEndPort().getObject().getName() + "." + rel.getEndPort().getName();
				
				s.append( OFFSET2 ).append( endObjName ).append( " = " ).append( startObjName ).append( ";\n" );
			}
			
		}
		
		for (String multiport : multiRels.keySet() ) {
			List<String> portlist = multiRels.get( multiport );
			String portarray = "";
			for (int i = 0, len = portlist.size(); i < len; i++) {
				String port = portlist.get( i );
				if( i != len - 1 ) {
					portarray += port + ", ";
				} else {
					portarray += port;
				}
			}
			s.append( OFFSET2 ).append( multiport ).append( " = [ " ).append( portarray ).append( " ];\n");
		}
		
		if(scheme.getSpecText() != null) {
		    String[] lines = scheme.getSpecText().split( "\n" ); 

		    for ( String string : lines ) {
		        s.append( OFFSET2 ).append( string ).append( "\n" );                
            }
		}
	
		if( goalAxiom != null ) {
			
			s.append( OFFSET2 );
			
			if( inputs != null ) {
				s.append( inputs ).append( " " );
			}
			
		    s.append( goalAxiom ).append( ";\n" );
		}
		
		s.append( OFFSET1 ).append("}@*/\n}\n");
		
		return s.toString();
	}

	/**
	 * Writes a field value as a literal of the field's type. Package
	 * descriptors and scheme files may write a float or long number without
	 * its suffix, which Java reads as a double (1.5) or an int (10000000000),
	 * so such a decimal number gets the suffix. Any other value, octal
	 * integers included, is written as it is.
	 * @param type the type of the field, or of the array's elements
	 * @param value the value as written
	 * @return the value to write into the specification
	 */
	static String literal(String type, String value) {
		String number = value.strip();
		if (type.equals(TYPE_FLOAT) && DECIMAL.matcher(number).matches()
				&& !OCTAL.matcher(number).matches()) {
			return number + "F";
		}
		if (type.equals(TYPE_LONG) && INTEGER.matcher(number).matches()
				&& !OCTAL.matcher(number).matches()) {
			return number + "L";
		}
		return value;
	}

	/**
	 * Generates the left hand side of a specification assignment and
	 * appends it to the buffer.
	 * @param obj the owner of the field
	 * @param field the field
	 * @param buf accumulator
	 */
	private void appendSpecFieldLHS(GObj obj, ClassField field,
			StringBuilder buf) {
		buf.append(OFFSET3);

		if (!obj.isSuperClass()) {
			buf.append(obj.getName());
			buf.append(".");
		}

		buf.append(field.getName());
		buf.append(" = ");
	}

	public static void generateSpecFromSchemeFile( String fileName, String className, VPackage pack, String workingDir ) {
        SchemeContainer container = new SchemeContainer( pack, workingDir );
        String ext = "." + CustomFileFilter.EXT.SYN.getExtension();
        File schemeFile = new File(workingDir, 
                fileName + ( fileName.endsWith( ext ) ? "" : ext ) );
        if( className == null ) {
            className = fileName.endsWith( ext ) 
                            ? fileName.substring( 0, fileName.length()-ext.length() ) 
                            : fileName;
        }
        if(schemeFile.exists()) {
            container.loadScheme( schemeFile );
            
            SpecGenerator gen = new SpecGenerator();
            String spec = "/* NB! Automatically generated by CoCoViLa, do not edit this file (it may be overwritten)*/\n\n" +  
                gen.generateSpec( container.getScheme(), className );
            
            try {
                FileWriter writer = new FileWriter( 
                        new File(schemeFile.getParentFile(), 
                                className + "." + gen.getFileFilter().getExtension() ) );
                try {
                    writer.write(spec);
                }
                finally {
                    writer.close();
                }
            } catch ( Exception e ) {
                e.printStackTrace();
            }
            
        } else
            System.err.println( "Scheme does not exit!" + className );
	}
	
	public static void init() {
		FactoryStorage.register( new Factory() );
	}
	
	static class Factory implements IFactory<SpecGenerator> {
		
		private static SpecGenerator instance;
		
		@Override
		public SpecGenerator getInstance() {
			if( instance == null ) {
				instance = new SpecGenerator();
			}
			return instance;
		}
		
		@Override
		public String getDescription() {
			return "SSP specification";
		}

    @Override
    public Class<ISpecGenerator> getInterfaceClass() {
      return ISpecGenerator.class;
    }		
	}

	@Override
	public CustomFileFilter getFileFilter() {
		return new CustomFileFilter( CustomFileFilter.EXT.JAVA );
	}
	
}


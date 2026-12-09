package ee.ioc.cs.vsle.parser;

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

import ee.ioc.cs.vsle.synthesize.*;
import ee.ioc.cs.vsle.util.TypeUtil;
import ee.ioc.cs.vsle.vclass.Alias;
import ee.ioc.cs.vsle.vclass.ClassField;
import org.antlr.v4.runtime.ANTLRInputStream;
import org.antlr.v4.runtime.CharStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentest4j.TestAbortedException;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * @author Pavel Grigorenko
 */
@ParameterizedClass(name = "{2}")
@MethodSource("data")
public abstract class AbstractParserTest {

  @Parameter(0)
  public TestSpecLoader specificationLoader;
  @Parameter(1)
  public TestSpecStorage specificationSourceProvider;
  @Parameter(2)
  public String testRunId;

  /**
   * Prefixes failures with the parser they occurred with: the build log
   * identifies an invocation of a parameterized class only by its index.
   */
  @RegisterExtension
  final TestExecutionExceptionHandler parserNameInFailures = (context, failure) -> {
    if (failure instanceof TestAbortedException) {
      throw failure; // an assumption does not hold: the test is skipped
    }
    String message = failure instanceof AssertionError ? failure.getMessage() : failure.toString();
    AssertionError named = new AssertionError("[" + testRunId + "] " + message, failure);
    named.setStackTrace(failure.getStackTrace()); // keep pointing at the failing line
    throw named;
  };

  public static Collection<Object[]> data() {
    AntlrSpecProvider antlrSpecProvider = new AntlrSpecProvider();
    StringSpecProvider stringSpecProvider = new StringSpecProvider();

    return Arrays.asList(new Object[][]{
            { new AntlrTestSpecLoader(new SpecificationLoader(antlrSpecProvider, null)), antlrSpecProvider, "ANTLR parser" },
            { new RegexParserTestSpecLoader(new SpecParser(stringSpecProvider)), stringSpecProvider, "REGEX parser" }});
  }

  @BeforeEach
  public void init() {
    specificationSourceProvider.reset();
    specificationLoader.reset();
  }

  AnnotatedClass loadSpec(String spec) {
    return specificationLoader.loadSpec(wrapSpec(spec));
  }

  ClassList loadSpecs(String spec) {
    return specificationLoader.loadSpecs(wrapSpec(spec));
  }

  static String wrapSpec(String spec) {
    return wrapSpec(spec, "TestSpec");
  }

  static String wrapSpec(String spec, String metaClassName) {
    return wrapSpecWithSuper(spec, metaClassName, null);
  }

  static String wrapSpecWithSuper(String spec, String metaClassName, String superSpec) {
    return "public class " + metaClassName + (superSpec != null && superSpec.length() > 0 ? " extends " + superSpec : "") + " {\n" +
            "    /*@ specification " + metaClassName + (superSpec != null && superSpec.length() > 0 ? " super " + superSpec : "") + " {\n" +
            "       " + spec + "\n" +
            "    }@*/\n" +
            "}\n";
  }

  static void assertClassRelation(AnnotatedClass ac, RelType rt, String outputName, String method) {
    for(ClassRelation cr : ac.getClassRelations()) {
      if(rt == cr.getType() && outputName.equals(cr.getOutput().getName()) && method.equals(cr.getMethod())) {
        return;//found
      }
    }
    fail("Class relation not found");
  }

  static ClassRelation assertClassRelation(AnnotatedClass ac, RelType rt, String[] inputs, String[] outputs, String method) {
    return assertClassRelation(ac, rt, inputs, outputs, new String[0], method);
  }

  static ClassRelation assertClassRelation(AnnotatedClass ac, RelType rt, String[] inputs, String[] outputs, String[] exceptions, String method) {
    for(ClassRelation cr : ac.getClassRelations()) {
      if(!checkClassRelation(cr, rt, inputs, outputs, exceptions, method)) {
        continue;
      }
      return cr;
    }
    fail("Class relation not found");
    return null;
  }

  static void assertClassRelation(ClassRelation cr, RelType rt, String[] inputs, String[] outputs, String method) {
    assertClassRelation(cr, rt, inputs, outputs, new String[0], method);
  }

  static void assertClassRelation(ClassRelation cr, RelType rt, String[] inputs, String[] outputs, String[] exceptions, String method) {
    if(!checkClassRelation(cr, rt, inputs, outputs, exceptions, method)) {
      fail("Class relation does not match");
    }
  }

  static boolean checkClassRelation(ClassRelation cr, RelType rt, String[] inputs, String[] outputs, String[] exceptions, String method) {
    if(rt != cr.getType()) { return false; }
    if(method != null && !method.equals(cr.getMethod())) { return false; }
    else if(method == null && cr.getMethod() != null) { return false; }
    if(inputs.length != cr.getInputs().size()) { return false; }
    int i = 0;
    for(ClassField cf : cr.getInputs()) {
      if(!cf.getName().equals(inputs[i++])) { return false; }
    }
    if(outputs.length != cr.getOutputs().size()) { return false; }
    i = 0;
    for(ClassField cf : cr.getOutputs()) {
      if(!cf.getName().equals(outputs[i++])) { return false; }
    }
    if(exceptions.length != cr.getExceptions().size()) { return false; }
    i = 0;
    for(ClassField cf : cr.getExceptions()) {
      if(!cf.getName().equals(exceptions[i++])) { return false; }
    }
    return true;
  }

  protected void assertAlias(AnnotatedClass ac, String aliasName, String[] boundVars) {
    assertAlias(ac, aliasName, boundVars, "Object");
  }

  protected void assertAlias(AnnotatedClass ac, String aliasName, String[] boundVars, String aliasType) {
    assertAlias(ac, aliasName, boundVars, aliasType, false);
  }

  protected void assertAlias(AnnotatedClass ac, String aliasName, String[] boundVars, String aliasType, boolean isWildcard) {
    assertNotNull(aliasType, "Alias type cannot be null");
    assertAliasType(ac, aliasName, aliasType);
    assertAliasBoundVars(ac, aliasName, boundVars);
    assertClassRelation(ac, RelType.TYPE_ALIAS, boundVars, vars(aliasName), "alias");
    if(!isWildcard) {
      assertClassRelation(ac, RelType.TYPE_ALIAS, vars(aliasName), boundVars, "alias");
    }
  }

  protected void assertAliasType(AnnotatedClass ac, String aliasName, String aliasType) {
    Alias alias = (Alias)ac.getFieldByName(aliasName);
    assertEquals(aliasType, alias.getVarType(), "alias var type is incorrect");
  }

  protected void assertAliasBoundVars(AnnotatedClass ac, String aliasName, String[] boundVars) {
    Alias alias = (Alias)ac.getFieldByName(aliasName);
    if (alias.isWildcard()) {
      assertEquals(0, alias.getVars().size(), "wildcard alias should have no bound vars");
    }
    else {
      assertEquals(boundVars.length, alias.getVars().size(), "number of bound variables in alias is incorrect");
    }
  }

  static String[] vars(String... vars) {
    return vars;
  }

  static class AntlrSpecProvider extends TestSpecStorage implements SpecificationSourceProvider {

    @Override
    public String getSource(String specificationName) {
      if(map.containsKey(specificationName)) {
        return map.get(specificationName);
      }
      throw new SpecificationNotFoundException("Not found: " + specificationName);
    }
  }

  static class StringSpecProvider extends TestSpecStorage implements SpecificationSourceProvider {

    @Override
    public String getSource(String specificationName) {
      return map.get(specificationName);
    }
  }

  static class TestSpecStorage {
    protected HashMap<String, String> map = new HashMap<String, String>();

    public void add(String className, String spec) {
      map.put(className, spec);
    }

    public void reset() {
      map.clear();
    }
  }

  abstract static class TestSpecLoader {
    abstract AnnotatedClass loadSpec(String spec);
    abstract ClassList loadSpecs(String spec);

    protected void reset() {}

    public boolean isAntlrParser() { return false; }
    public boolean isRegexParser() { return false; }
  }

  static class AntlrTestSpecLoader extends TestSpecLoader {

    private final SpecificationLoader specificationLoader;

    AntlrTestSpecLoader(SpecificationLoader specificationLoader) {

      this.specificationLoader = specificationLoader;
    }

    @Override
    public AnnotatedClass loadSpec(String spec) {
      return specificationLoader.loadSpecification(wrapSpec(spec), null);
    }

    @Override
    public ClassList loadSpecs(String spec) {
      specificationLoader.loadSpecification(spec, null);
      return specificationLoader.getLoadedSpecifications();
    }

    @Override
    protected void reset() {
      specificationLoader.reset();
    }

    public boolean isAntlrParser() { return true; }
  }

  static class RegexParserTestSpecLoader extends TestSpecLoader {

    private final SpecParser specParser;

    public RegexParserTestSpecLoader(SpecParser specParser) {
      this.specParser = specParser;
    }

    @Override
    public AnnotatedClass loadSpec(String spec) {
      return loadSpecs(spec).iterator().next();
    }

    @Override
    ClassList loadSpecs(String spec) {
      return specParser.parseSpecification(spec, TypeUtil.TYPE_THIS, null);
    }

    public boolean isRegexParser() { return true; }
  }
}

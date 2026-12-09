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

import ee.ioc.cs.vsle.synthesize.AnnotatedClass;
import ee.ioc.cs.vsle.synthesize.RelType;
import ee.ioc.cs.vsle.synthesize.SpecParseException;
import ee.ioc.cs.vsle.vclass.ClassField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * @author Pavel Grigorenko
 */
public class VariableDeclarationTest extends AbstractParserTest {

  @Test
  public void testPrimitiveTypeDeclaration_twoVarsInOneLine() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "int a = 2, b;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "a", "int");
    checkVarAndType(ac, "b", "int");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "a", "a= 2");
  }

  @Test
  public void testPrimitiveTypeDeclaration_withExtraComma() {
    String spec = "int a, b,;";
    assertThrows(SpecParseException.class, () -> loadSpec(spec));
  }

  @Test
  public void testJavaTypeDeclaration_singleVar() {
    String spec = "Set set;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "set", "Set");
  }

  @Test
  public void testJavaTypeDeclaration_withAssignment() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "Integer i = new Integer(1);";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "i", "Integer");
  }

  @Test
  public void testJavaTypeDeclaration_fullyQualified() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "java.lang.Double d = 12D;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "d", "java.lang.Double");
  }

  @Test
  public void testJavaTypeDeclaration_withGenericsAndDiamond() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "List<String> list = new ArrayList<>();";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "list", "List<String>");
  }

  @Test
  public void testStringDeclaration_literalAssignment() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "String s = \"my string\";";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "s", "String");
  }

  @Test
  public void testStringDeclaration_literalAssignment_separateLine() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "String s;\n" +
            "s = \"my string\";";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "s", "String");
  }

  @Test
  public void testStringDeclaration_literalAssignment_withNestedQuotes() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "String s = \"hello \\\"WORLD\\\"!\";";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "s", "String");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "s", "s = \"hello \\\"WORLD\\\"!\"");
  }

  @Test
  public void testStringDeclaration_newInstance_oneLine() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "String s2 = new String(\"my second string\");";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "s2", "String");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "s2", "s2 = new String(\"my second string\")");
  }

  @Test
  public void testStringDeclaration_newInstance_separateDeclAndAssignment() {
    String spec = "String s;\n" +
            "s = new String(\"my second string\");";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "s", "String");
    assertClassRelation(ac, RelType.TYPE_EQUATION, vars(), vars("s"), "s = new String(\"my second string\")");
  }

  @Test
  public void testPrimitiveArrayDeclaration_ints() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "int[] arr = new int[]{1,2,3};";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "arr", "int[]");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "arr", "arr = new int[]{1,2,3}");
  }

  @Test
  public void testStringArrayDeclaration() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "String[] arr = new String[]{\"1\",\"2\",\"3\"};";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "arr", "String[]");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "arr", "arr = new String[]{\"1\",\"2\",\"3\"}");
  }

  @Test
  public void testMetaclassDeclaration() {
    specificationSourceProvider.add("Metaclass", wrapSpec( "int a;\n int b = 2;\n" ));
    String spec = "Metaclass mc;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "mc", "Metaclass");
  }

  @Test
  public void testMetaclassDeclaration_inlineAssignments() {
    assumeTrue(specificationLoader.isAntlrParser());

    specificationSourceProvider.add("Metaclass", wrapSpec( "int a;\n int b = 2;\n" ));
    String spec = "Metaclass a (a=1), b;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "a", "Metaclass");
    checkVarAndType(ac, "b", "Metaclass");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "a.a", "a.a= 1");
  }

  @Test
  public void testMetaclassDeclaration_inlineFaultyAssignment() {
    specificationSourceProvider.add("Metaclass", wrapSpec( "int a;\n int b = 2;\n" ));
    String spec = "Metaclass a (a=1, b=), b;";
    assertThrows(SpecParseException.class, () -> loadSpec(spec));
  }

  @Test
  public void testMetaclassDeclaration_inlineAssignmentsWithExpressions() {
    assumeTrue(specificationLoader.isAntlrParser());

    specificationSourceProvider.add("Metaclass", wrapSpec( "int a;\n int b = 2;\n" ));
    String spec = "Metaclass a (a=1+2, b=a*3);";
    AnnotatedClass ac = loadSpec(spec);
    assertClassRelation(ac, RelType.TYPE_EQUATION, "a.a", "a.a= (1 + 2)");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "a.b", "a.b= (a * 3)");
  }

  @Test
  public void testStaticPrimitiveTypeDeclaration_twoVarsInOneLine() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "static int a = 2, b;";
    AnnotatedClass ac = loadSpec(spec);
    ClassField a = checkVarAndType(ac, "a", "int");
    ClassField b = checkVarAndType(ac, "b", "int");
    assertClassRelation(ac, RelType.TYPE_EQUATION, "a", "a= 2");
    assertTrue(a.isStatic(), "Should be static");
    assertTrue(b.isStatic(), "Should be static");
  }

  @Test
  public void testConstantPrimitiveTypeDeclaration_withAssignment() {
    String spec = "const double PI = 3.14;";
    AnnotatedClass ac = loadSpec(spec);
    ClassField PI = checkVarAndType(ac, "PI", "double");
    assertTrue(PI.isConstant(), "Should be constant");
    assertEquals("3.14", PI.getValue());
    assertTrue(ac.getClassRelations().size() == 0, "Should be no class relations");
  }

  @Test
  public void testPrimitiveCharTypeDeclaration_withAssignment() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "char c = '+';";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "c", "char");
    assertClassRelation(ac, RelType.TYPE_EQUATION, vars(), vars("c"), "c = '+'");
  }

  @Test
  public void testPrimitiveCharTypeDeclaration_separateDeclAndAssignment() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "char c;" +
                  "c = '+';";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "c", "char");
    assertClassRelation(ac, RelType.TYPE_EQUATION, vars(), vars("c"), "c = '+'");
  }

  @Test
  public void testPrimitiveBooleanTypeDeclaration_withAssignment() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "boolean b = true;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "b", "boolean");
    assertClassRelation(ac, RelType.TYPE_EQUATION, vars(), vars("b"), "b = true");
  }

  @Test
  public void testPrimitiveBooleanTypeDeclaration_separateDeclAndAssignment() {
    assumeTrue(specificationLoader.isAntlrParser());

    String spec = "boolean b;" +
                  "b = false;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "b", "boolean");
    assertClassRelation(ac, RelType.TYPE_EQUATION, vars(), vars("b"), "b = false");
  }

  @Test
  public void testConstantPrimitiveTypeDeclaration_withAssignmentFromExternalClass() {
    String spec = "const double PI = Math.PI;";
    AnnotatedClass ac = loadSpec(spec);
    ClassField PI = checkVarAndType(ac, "PI", "double");
    assertTrue(PI.isConstant(), "Should be constant");
    assertEquals("Math.PI", PI.getValue());
    assertTrue(ac.getClassRelations().size() == 0, "Should be no class relations");
  }

  @Test
  public void testConstantPrimitiveTypeDeclaration_noAssignment() {
    String spec = "const double PI;";
    assertThrows(SpecParseException.class, () -> loadSpec(spec));
  }

  @Test
  public void testVoidTypeDeclaration() {
    String spec = "void ready;";
    AnnotatedClass ac = loadSpec(spec);
    checkVarAndType(ac, "ready", "void");
  }

  @Test
  public void testDoubleDeclaration_twoVars() {
    String spec = "double x;" +
            "int x;";
    assertThrows(SpecParseException.class, () -> loadSpec(spec));
  }

  @Test
  public void testDoubleDeclaration_constAndVar() {
    String spec = "const double x = 2.0;" +
            "int x;";
    assertThrows(SpecParseException.class, () -> loadSpec(spec));
  }

  @Test
  public void testDoubleDeclaration_varAndAlias() {
    String spec = "double x;" +
            "alias x;";
    assertThrows(SpecParseException.class, () -> loadSpec(spec));
  }

  private ClassField checkVarAndType(AnnotatedClass ac, String var, String type) {
    assertTrue(ac.hasField(var), "Variable '" + var + "' not found");
    ClassField classField = ac.getFieldByName(var);
    assertEquals(type, classField.getType(), "Type of variable '" + var + "' is incorrect");
    return classField;
  }
}

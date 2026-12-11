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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * A field value is written into the specification as the literal of the
 * field's type: Java reads an unsuffixed 1.5 as a double and 10000000000 as
 * an (out of range) int, so decimal float and long values get their suffix.
 */
public class SpecGeneratorTest {

    @Test
    public void aFloatValueGetsItsSuffix() {
        assertEquals("1.0F", SpecGenerator.literal("float", "1.0"));
        assertEquals("-2.5F", SpecGenerator.literal("float", "-2.5"));
        assertEquals(".5F", SpecGenerator.literal("float", ".5"));
        assertEquals("1e3F", SpecGenerator.literal("float", "1e3"));
        assertEquals("2F", SpecGenerator.literal("float", "2"));
    }

    @Test
    public void aLongValueGetsItsSuffix() {
        assertEquals("10000000000L", SpecGenerator.literal("long", "10000000000"));
        assertEquals("-5L", SpecGenerator.literal("long", "-5"));
    }

    @Test
    public void anOctalIntegerKeepsItsValue() {
        // 010 is 8 as an integer, while 010F and 010.5F are decimal
        assertEquals("010", SpecGenerator.literal("float", "010"));
        assertEquals("-010", SpecGenerator.literal("float", "-010"));
        assertEquals("0F", SpecGenerator.literal("float", "0"));
        assertEquals("010.5F", SpecGenerator.literal("float", "010.5"));
        // 037777777777 is the int -1, while 037777777777L is 4294967295
        assertEquals("037777777777", SpecGenerator.literal("long", "037777777777"));
        assertEquals("010", SpecGenerator.literal("long", "010"));
        assertEquals("0L", SpecGenerator.literal("long", "0"));
    }

    @Test
    public void surroundingSpaceIsDropped() {
        assertEquals("1.5F", SpecGenerator.literal("float", " 1.5 "));
        assertEquals("7L", SpecGenerator.literal("long", " 7\n"));
    }

    @Test
    public void aSuffixedValueIsKept() {
        assertEquals("1.0f", SpecGenerator.literal("float", "1.0f"));
        assertEquals("1.0F", SpecGenerator.literal("float", "1.0F"));
        assertEquals("1.0d", SpecGenerator.literal("float", "1.0d"));
        assertEquals("5L", SpecGenerator.literal("long", "5L"));
        assertEquals("5l", SpecGenerator.literal("long", "5l"));
    }

    @Test
    public void anExpressionIsKept() {
        assertEquals("(float) Math.PI", SpecGenerator.literal("float", "(float) Math.PI"));
        assertEquals("Long.MAX_VALUE", SpecGenerator.literal("long", "Long.MAX_VALUE"));
        assertEquals("0x1F", SpecGenerator.literal("long", "0x1F"));
        assertEquals("1.5", SpecGenerator.literal("long", "1.5"));
    }

    @Test
    public void otherTypesAreKept() {
        assertEquals("1.0", SpecGenerator.literal("double", "1.0"));
        assertEquals("1", SpecGenerator.literal("int", "1"));
        assertEquals("1", SpecGenerator.literal("short", "1"));
        assertEquals("true", SpecGenerator.literal("boolean", "true"));
        assertEquals(" 1.0 ", SpecGenerator.literal("double", " 1.0 "));
    }
}

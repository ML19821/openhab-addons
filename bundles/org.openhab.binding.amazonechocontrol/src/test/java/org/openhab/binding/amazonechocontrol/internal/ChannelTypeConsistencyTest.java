/*
 * Copyright (c) 2010-2026 Contributors to the openHAB project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.openhab.binding.amazonechocontrol.internal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.openhab.binding.amazonechocontrol.internal.smarthome.Constants;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.thing.type.ChannelTypeUID;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Checks that the channel types in thing-types.xml and in the code match.
 *
 * @author Martin Littkovsky - Initial contribution
 */
class ChannelTypeConsistencyTest {
    private static Document thingTypes;

    @BeforeAll
    static void readThingTypes() throws Exception {
        try (InputStream xml = ChannelTypeConsistencyTest.class.getResourceAsStream("/OH-INF/thing/thing-types.xml")) {
            thingTypes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(Objects.requireNonNull(xml));
        }
    }

    @Test
    void everyChannelTypeIsDefinedAndUsed() throws IllegalAccessException {
        Set<String> used = new TreeSet<>(channelTypesInCode());
        elements("channel").map(channel -> channel.getAttribute("typeId")).filter(id -> !id.startsWith("system."))
                .forEach(used::add);

        Set<String> defined = elements("channel-type").map(type -> type.getAttribute("id"))
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(used, defined);
    }

    @Test
    void humidityIsShownInPercent() {
        String pattern = elements("channel-type").filter(type -> "relativeHumidity".equals(type.getAttribute("id")))
                .map(type -> ((Element) type.getElementsByTagName("state").item(0)).getAttribute("pattern")).findAny()
                .orElseThrow();

        String shown = assertDoesNotThrow(() -> new QuantityType<>("45.5 %").format(pattern));

        assertTrue(shown.matches("45[.,]5 %"), shown);
    }

    private static Set<String> channelTypesInCode() throws IllegalAccessException {
        Set<String> ids = new TreeSet<>();
        for (Field field : Constants.class.getFields()) {
            if (field.get(null) instanceof ChannelTypeUID channelType) {
                ids.add(channelType.getId());
            }
        }
        return ids;
    }

    private static Stream<Element> elements(String name) {
        NodeList nodes = thingTypes.getElementsByTagName(name);
        return IntStream.range(0, nodes.getLength()).mapToObj(i -> (Element) nodes.item(i));
    }
}

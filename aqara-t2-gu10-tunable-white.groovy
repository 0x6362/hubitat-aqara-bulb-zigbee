// SPDX-License-Identifier: GPL-3.0-only

metadata {
    definition(name: "Aqara T2 GU10 Tunable White", namespace: "local", author: "Local") {
        capability "Actuator"
        capability "Light"
        capability "Switch"
        capability "SwitchLevel"
        capability "ChangeLevel"
        capability "ColorTemperature"
        capability "Configuration"
        capability "Refresh"
        command "flash"
        command "presetLevel", [[name: "Brightness*", type: "NUMBER", description: "Brightness from 1 to 100 percent"]]
        attribute "powerRestoreMode", "enum", ["off", "on", "reverse", "restore"]
    }
    preferences {
        input "levelFadeSeconds", "decimal", title: "Brightness transition (seconds)", defaultValue: 0, range: "0..60"
        input "whiteFadeSeconds", "decimal", title: "White temperature transition (seconds)", defaultValue: 0, range: "0..60"
        input "onFadeSeconds", "decimal", title: "Fade on (seconds, optional)", range: "0..10"
        input "offFadeSeconds", "decimal", title: "Fade off (seconds, optional)", range: "0..10"
        input "minimumBrightness", "number", title: "Minimum brightness (percent, optional)", range: "1..99"
        input "dimRate", "enum", title: "Continuous dimming speed", options: ["5": "Slow", "15": "Medium", "25": "Fast"], defaultValue: "15"
        input "restoreMode", "enum", title: "After a power outage", options: [keep: "Keep bulb setting", off: "Off", on: "On", restore: "Restore previous state"], defaultValue: "keep"
        input "debugLogging", "bool", title: "Log Zigbee commands and reports", defaultValue: false
        input "eventLogging", "bool", title: "Log reported light changes", defaultValue: true
    }
}

List<String> on() {
    if (state.presetBrightness != null) {
        return moveToLevel(brightness(state.presetBrightness), settings.onFadeSeconds)
    }
    return switchCommands(true, settings.onFadeSeconds)
}

List<String> off() {
    return switchCommands(false, settings.offFadeSeconds)
}

private List<String> switchCommands(boolean enabled, Number seconds) {
    int wait = Math.max(2000, transitionTime(seconds) * 100 + 400)
    return [command(0x0006, enabled ? 1 : 0), "delay ${wait}".toString()] + refresh()
}

List<String> setLevel(Number percent, Number seconds = null) {
    state.remove("presetBrightness")
    return moveToLevel(brightness(percent), seconds != null ? seconds : settings.levelFadeSeconds)
}

List<String> presetLevel(Number percent) {
    int level = brightness(Math.max(1d, percent.doubleValue()))
    if (device.currentValue("switch") == "on") return setLevel(level)
    state.presetBrightness = level
    return []
}

private int brightness(Number percent) {
    int minimum = Math.max(1, Math.min(99, settings.minimumBrightness?.intValue() ?: 1))
    return percent <= 0 ? 0 : Math.max(minimum, Math.min(100, Math.round(percent.doubleValue()) as int))
}

private List<String> moveToLevel(int percent, Number seconds) {
    int transition = transitionTime(seconds)
    return [levelCommand(percent, transition), transitionDelay(transition)] + refresh()
}

private String levelCommand(int percent, int transition) {
    int level = Math.round(percent * 254d / 100) as int
    return command(0x0008, 0x04, byteHex(level) + uint16le(transition))
}

List<String> startLevelChange(String direction) {
    if (!(direction in ["up", "down"]) || device.currentValue("switch") != "on") return []
    int rate = (settings.dimRate ?: "15").toInteger()
    int zigbeeRate = Math.round(rate * 254d / 100) as int
    return [command(0x0008, 0x01, byteHex(direction == "up" ? 0 : 1) + byteHex(zigbeeRate))]
}

List<String> stopLevelChange() {
    return [command(0x0008, 0x03), "delay 250"] + refresh()
}

List<String> flash() {
    return [command(0x0003, 0x00, uint16le(5))]
}

List<String> setColorTemperature(Number kelvin, Number level = null, Number seconds = null) {
    int mired = kelvinToMired(kelvin)
    int transition = transitionTime(seconds != null ? seconds : settings.whiteFadeSeconds)
    String temperatureCommand = command(0x0300, 0x0A, uint16le(mired) + uint16le(transition))
    if (level == null) return [temperatureCommand, transitionDelay(transition)] + refresh()

    state.remove("presetBrightness")
    int levelTransition = transitionTime(seconds != null ? seconds : settings.levelFadeSeconds)
    return [levelCommand(brightness(level), levelTransition), "delay 250", temperatureCommand,
            transitionDelay(Math.max(transition, levelTransition))] + refresh()
}

private static int kelvinToMired(Number kelvin) {
    return Math.round(1000000d / Math.max(2700, Math.min(6500, kelvin.intValue()))) as int
}

private static String transitionDelay(int deciseconds) {
    return "delay ${deciseconds * 100 + 400}"
}

List<String> refresh() {
    return read(0x0006, 0x0000) + read(0x0008, 0x0000) + read(0x0300, 0x0007)
}

List<String> configure() {
    String address = "0x${device.deviceNetworkId} 0x01"
    List<String> commands = []
    ["0006", "0008", "0300"].each { cluster ->
        commands += ["zdo bind ${address} 0x01 0x${cluster} {${device.zigbeeId}} {}", "delay 250"]
    }
    return commands + [
        "he cr ${address} 0x0006 0x0000 0x10 0 3600 {}", "delay 250",
        "he cr ${address} 0x0008 0x0000 0x20 1 3600 {01}", "delay 250",
        "he cr ${address} 0x0300 0x0007 0x21 1 3600 {0100}", "delay 250"
    ] + read(0x0000, 0x0004) + read(0x0000, 0x0005) + applyPreferences() + refresh()
}

List<String> updated() {
    return applyPreferences() + refresh()
}

private List<String> applyPreferences() {
    List<String> commands = []
    if (settings.onFadeSeconds != null) {
        commands += zigbee.writeAttribute(0x0008, 0x0012, 0x21, transitionTime(settings.onFadeSeconds), [destEndpoint: 0x01], 250)
    }
    if (settings.offFadeSeconds != null) {
        commands += zigbee.writeAttribute(0x0008, 0x0013, 0x21, transitionTime(settings.offFadeSeconds), [destEndpoint: 0x01], 250)
    }

    Map aqara = [destEndpoint: 0x01, mfgCode: 0x115F]
    if (settings.minimumBrightness != null) {
        commands += zigbee.writeAttribute(0xFCC0, 0x0515, 0x20, brightness(1), aqara, 250)
    }
    Map restoreValues = [off: 0, on: 1, restore: 3]
    Integer requested = restoreValues[settings.restoreMode]
    if (requested != null) {
        commands += zigbee.writeAttribute(0xFCC0, 0x0517, 0x20, requested, aqara, 250)
    }
    return commands + zigbee.readAttribute(0xFCC0, 0x0517, aqara, 250)
}

void parse(String description) {
    if (!description.startsWith("read attr -")) return
    Map report = zigbee.parseDescriptionAsMap(description)
    if (report.endpoint != "01") return
    if (settings.debugLogging == true) log.debug "${device.displayName}: endpoint 01 report ${report.cluster}/${report.attrId}"
    parseAttribute(report.clusterInt, report)
    report.additionalAttrs?.each { attribute -> parseAttribute(report.clusterInt, attribute) }
}

private void parseAttribute(Integer cluster, Map attribute) {
    String value = attribute.value
    if (!value) return
    Integer id = attribute.attrInt
    if (cluster == 0x0000) {
        if (id == 0x0004 || id == 0x0005) {
            String key = id == 0x0004 ? "manufacturer" : "model"
            device.updateDataValue(key, value)
            log.info "${device.displayName} endpoint 01 ${key}=${value}"
        }
        return
    }
    if (!(value ==~ /[0-9A-Fa-f]{2,4}/)) return
    int number = Integer.parseInt(value, 16)
    if (cluster == 0x0006 && id == 0x0000 && number in [0, 1]) {
        String switchValue = number == 1 ? "on" : "off"
        reportEvent("switch", switchValue)
        confirmPreset(switchValue, device.currentValue("level"))
    }
    if (cluster == 0x0008 && id == 0x0000 && number <= 254) {
        int percent = Math.round(number * 100d / 254) as int
        reportEvent("level", percent, "%")
        confirmPreset(device.currentValue("switch"), percent)
    }
    if (cluster == 0x0300 && id == 0x0007 && number > 0 && number < 0xFFFF) {
        int kelvin = Math.max(2700, Math.min(6500, Math.round(1000000d / number) as int))
        reportEvent("colorTemperature", kelvin, "K")
        reportEvent("colorName", whiteName(kelvin))
    }
    if (cluster == 0xFCC0 && id == 0x0517 && number in 0..3) {
        reportEvent("powerRestoreMode", ["off", "on", "reverse", "restore"][number])
    }
}

private void confirmPreset(String switchValue, Number percent) {
    if (switchValue == "on" && percent != null && state.presetBrightness == percent.intValue()) {
        state.remove("presetBrightness")
    }
}

private void reportEvent(String name, Object value, String unit = "") {
    if (settings.eventLogging != false && device.currentValue(name) != value) {
        log.info "${device.displayName}: ${name} is ${value}${unit}"
    }
    sendEvent(name: name, value: value, unit: unit)
}

private static String whiteName(int kelvin) {
    if (kelvin < 3000) return "Soft White"
    if (kelvin < 3500) return "Warm White"
    if (kelvin < 4500) return "Neutral White"
    if (kelvin < 5500) return "Cool White"
    return "Daylight"
}

private String command(int cluster, int commandId, String payload = "") {
    if (settings.debugLogging == true) log.debug "${device.displayName}: endpoint 01 command ${cluster}/${commandId}"
    return "he cmd 0x${device.deviceNetworkId} 0x01 0x${zigbee.convertToHexString(cluster, 4)} 0x${byteHex(commandId)} {${payload}}"
}

private List<String> read(int cluster, int attribute) {
    return zigbee.readAttribute(cluster, attribute, [destEndpoint: 0x01], 250)
}

private static int transitionTime(Number seconds) {
    return Math.round(Math.max(0d, Math.min(6553.4d, seconds?.doubleValue() ?: 0d)) * 10) as int
}

private String byteHex(int value) {
    return zigbee.convertToHexString(value & 0xFF, 2)
}

private String uint16le(int value) {
    return byteHex(value) + byteHex(value >> 8)
}

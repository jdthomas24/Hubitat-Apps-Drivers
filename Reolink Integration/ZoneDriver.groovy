/**
 * Reolink Zone (Component Driver)
 * Version: 1.6.27
 *
 * One line or zone from Perimeter Protection in the Reolink app (line crossing, zone intrusion or zone
 * loitering), as a motion sensor. A child of its Camera/Doorbell device, created and updated by the app
 * when "Devices for lines and zones" is on there. Has no commands and never talks to the camera.
 *
 * Data values: kind, zoneName and types come from the camera's settings; slot is the position its events use
 * (removed when the line or zone is gone); label is the last one the app gave it.
 */
metadata {
    definition(name: "Reolink Zone", namespace: "jdthomas24", author: "Jason", component: true) {
        capability "Motion Sensor"
        capability "Sensor"

        // Only the ones this line or zone detects are ever set.
        attribute "person", "enum", ["active", "inactive"]
        attribute "vehicle", "enum", ["active", "inactive"]
        attribute "pet", "enum", ["active", "inactive"]
        attribute "status", "string"     // OK, or why it no longer updates
    }
}

def installed() {}
def updated() {}

/** Called by the app with this line or zone's settings from the camera. types: people, vehicle, dog_cat. */
def receiveZone(String zoneName, Integer slot, List types) {
    device.updateDataValue("zoneName", zoneName)
    device.updateDataValue("slot", slot.toString())
    device.updateDataValue("types", types.join(","))
    ["people", "vehicle", "dog_cat"].each { type ->
        String attr = attrFor(type)
        if (!(type in types)) device.deleteCurrentState(attr)
        else if (device.currentValue(attr) == null) sendEvent(name: attr, value: "inactive")
    }
    if (device.currentValue("motion") == null) sendEvent(name: "motion", value: "inactive")
    sendEvent(name: "status", value: "OK")
}

/** Called by the app when this line or zone no longer gets events. The device stays, since rules may use it. */
def receiveZoneGone(String why) {
    device.removeDataValue("slot")
    receiveDetection([])
    sendEvent(name: "status", value: why)
}

/**
 * Called by the app with what is detected here now, empty = nothing. No check for unchanged values: currentValue
 * can still be old when two pushes come milliseconds apart, and a missed "inactive" would stick. The types go
 * before motion, so a rule started by motion reads the right ones.
 */
def receiveDetection(List types) {
    List known = (device.getDataValue("types") ?: "").tokenize(",")
    ["people", "vehicle", "dog_cat"].each { type ->
        if (type in known || type in types) sendEvent(name: attrFor(type), value: type in types ? "active" : "inactive")
    }
    sendEvent(name: "motion", value: types ? "active" : "inactive")
}

private String attrFor(String type) {
    return type == "people" ? "person" : (type == "dog_cat" ? "pet" : type)
}

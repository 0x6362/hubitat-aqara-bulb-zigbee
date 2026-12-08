# Aqara T2 GU10 Zigbee driver for Hubitat

A Hubitat driver for the Aqara LED Bulb T2 GU10 tunable-white model LB-L03E (`lumi.light.agl006`).

Supports on/off, brightness, and white temperature with Zigbee state reporting. The driver also supports continuous dimming, a brightness preset for the next Hubitat On command, and a five-second Flash command for identifying the bulb.

### Why
Hubitat can record endpoint `0x15` during pairing. The driver sends lighting commands, status reads, and reporting setup to endpoint `0x01`.


## Install / How

1. In Hubitat, open **Drivers Code → Add driver**, paste [the driver source](aqara-t2-gu10-tunable-white.groovy), and save.
2. Pair the Bulb
3. Open the paired bulb. Under **Device Info → Type**, select **Aqara T2 GU10 Tunable White** and save.
4. On the **Commands** tab, choose **Configure**. Check **Current States** for the values reported by the bulb. Use **Refresh** to request them again.

Use **Preferences** to set fades, minimum brightness, dimming speed, power-outage behavior, and logging. On/off fades and minimum brightness are optional. **Power Restore Mode** in **Current States** reflects the bulb’s readback.

Basic lighting controls and reporting were verified on Hubitat platform 2.5.3.133 with model `lumi.light.agl006`. The advanced controls have been tested with a simulated Hubitat device and still need hardware verification.

## License + Acknowledgements
The [Hubitat Advanced Zigbee CT Bulb driver](https://github.com/hubitat/HubitatPublic/blob/master/examples/drivers/advancedZigbeeCTbulb.groovy) served as a behavioral reference. The [Zigbee2MQTT Aqara device definitions](https://github.com/Koenkk/zigbee-herdsman-converters/blob/master/src/devices/lumi.ts) document the bulb’s settings.

[GNU General Public License, version 3](LICENSE).

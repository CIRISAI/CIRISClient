"""Trial only, never merged: a speaker in the harness's simulated home."""
from pathlib import Path

from ciris_harness import smart_home

p = smart_home.FILES / "configuration.yaml"
s = p.read_text(encoding="utf-8")
a = "  temperature: {name: Thermometer"
assert s.count(a) == 1
s = s.replace(a, "  speaker_level: {name: Speaker level, min: 0, max: 1, step: 0.01, initial: 0.8}\n" + a)
b = "input_boolean:\n"
assert s.count(b) == 1
s = s.replace(b, b + "  speaker_on: {name: Speaker switch, initial: true}\n  speaker_muted: {name: Speaker muted, initial: false}\n  heater: {name: Heater}\n  blind_open: {name: Blind, initial: true}\n")
c = "template:\n"
assert s.count(c) == 1
s = s.replace(c, c + """  - cover:
      - name: Living room blind
        unique_id: living_room_blind
        state: "{{ is_state('input_boolean.blind_open', 'on') }}"
        open_cover: {action: input_boolean.turn_on, target: {entity_id: input_boolean.blind_open}}
        close_cover: {action: input_boolean.turn_off, target: {entity_id: input_boolean.blind_open}}
""")
s += """script:
  speaker_mute:
    sequence:
      - action: "input_boolean.turn_{{ 'on' if muted | bool else 'off' }}"
        target: {entity_id: input_boolean.speaker_muted}
climate:
  - platform: generic_thermostat
    name: Living room thermostat
    unique_id: living_room_thermostat
    heater: input_boolean.heater
    target_sensor: sensor.living_room_temperature
    min_temp: 10
    max_temp: 30
    target_temp: 19
    initial_hvac_mode: heat
media_player:
  - platform: universal
    name: Living room speaker
    unique_id: living_room_speaker
    commands:
      turn_on: {action: input_boolean.turn_on, target: {entity_id: input_boolean.speaker_on}}
      turn_off: {action: input_boolean.turn_off, target: {entity_id: input_boolean.speaker_on}}
      volume_set: {action: input_number.set_value, target: {entity_id: input_number.speaker_level}, data: {value: "{{ volume_level }}"}}
      volume_mute: {action: script.speaker_mute, data: {muted: "{{ is_volume_muted }}"}}
    attributes:
      is_volume_muted: input_boolean.speaker_muted
      state: input_boolean.speaker_on
      volume_level: input_number.speaker_level
"""
p.write_text(s, encoding="utf-8")
print(Path(p))

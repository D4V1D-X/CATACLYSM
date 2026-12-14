"""Field Manual pages (lang) and the large reactor's assets. Run from the repo root:  python3 tools/gen_manual_reactor.py"""
import json
import os

A = 'src/main/resources/assets/cataclysmx/'
D = 'src/main/resources/data/'
B = '§'  # formatting code

H = lambda s: f'{B}l{s}{B}r'  # heading / bold
RED = lambda s: f'{B}4{s}{B}0'
BLUE = lambda s: f'{B}9{s}{B}0'
GREEN = lambda s: f'{B}2{s}{B}0'
PURP = lambda s: f'{B}5{s}{B}0'
GREY = lambda s: f'{B}8{s}{B}0'

PAGES = [
    # 1
    f"\n{B}4{B}l   CATACLYSM{B}r\n{B}l  FIELD MANUAL{B}r\n\n{GREY('Power, uranium, reactors, nuclear weapons and how to launch them.')}\n\n{GREY('Lost this book? Craft a new one: Book + Raw Uranium.')}",
    # 2
    f"{H('CONTENTS')}\n3  Getting started\n5  Ores & metals\n7  Power\n9  Radiation   11 Uranium\n13 Plutonium\n14 Small reactor\n16 Large reactor\n23 Bomb parts\n26 The bomb\n28 Missiles\n30 Launching\n33 Doors   34 Surviving",
    # 3 getting started
    f"{H('GETTING STARTED')}\n\nAlmost everything is made of {H('Steel')}.\n\n{H('Steel Blend')}: 1 Iron Ingot + 2 Coal (or Charcoal), any shape.\n\nSmelt it into a {H('Steel Ingot')}.\n\n{H('Steel Sheet')}: 4 Steel Ingots in a square.",
    # 4
    f"{H('CIRCUIT BOARD')}\n\nThe brain of every machine.\n\nQuartz in the middle, a Gold Nugget each side, and Copper Ingot, Redstone, Copper Ingot along the top and bottom rows.\n\n{GREY('Makes 2.')}",
    # 5 ores
    f"{H('ORES')}\n\nFive new ores, in stone and deepslate:\n\n{GREEN('Uranium')} y -48 to 40\nLead      y -32 to 72\nTitanium  y -64 to 24\nBeryllium y -64 to 8 (rare)\n{B}6Sulfur{B}0   below y -8\n\n{GREY('Iron pickaxe or better.')}",
    # 6
    f"{H('METALS')}\n\nSmelt raw ore in a furnace or blast furnace to get ingots.\n\n{H('Sheets')}: 4 ingots in a square make a Steel, Titanium or Lead Sheet.\n\n{RED('Uranium is radioactive.')} Don't carry piles of it around.",
    # 7 power
    f"{H('POWER')}\n\nMachines run on FE (works with other power mods too).\n\n{H('Combustion Generator')}: burns furnace fuel, 60 FE/t.\n{H('Solar Panel')}: 15 FE/t in daylight under open sky.\n{H('Battery Box')}: stores 2,000,000 FE.",
    # 8
    f"{H('CABLES')}\n\n{H('Power Cable')} (makes 12):\nDried Kelp row\nCopper Ingot row\nDried Kelp row\n\nCables join up with anything they touch: generators, batteries, machines.",
    # 9 radiation
    f"{H('RADIATION')}\n\nUranium, plutonium, fuel rods, waste, meltdowns and nuclear blasts are radioactive.\n\nRadiation builds up a {H('dose')} in your body: sickness, then weakness, then {RED('death at 1000 RAD')}.",
    # 10
    f"{H('STAY ALIVE')}\n\n{H('Geiger Counter')}: hold it to hear and read radiation.\n{H('Hazmat Suit')}: Lead Sheets and Yellow Wool. A full set blocks 97%.\n{H('Rad-X')}: halves radiation for 5 minutes.\n{H('RadAway')}: flushes out 250 RAD.",
    # 11 centrifuge
    f"{H('GAS CENTRIFUGE')}\n\nPiston in the middle, Titanium Sheets either side, Circuit Board above, Redstone Block below, Steel Sheets in the corners.\n\nNeeds 60 FE/t. Put Uranium Ingots in the left slot.",
    # 12
    f"{H('ENRICHMENT')}\n\nEach Uranium Ingot gives 6 {H('U-238 Nuggets')} and 1 or 2 {GREEN('U-235 Nuggets')}.\n\n9 U-235 Nuggets = 1 {GREEN('U-235 Ingot')}.\n\n{GREY('U-235 is what makes a bomb go off. One core takes 4 ingots.')}",
    # 13 plutonium
    f"{H('PLUTONIUM')}\n\n1. {H('Empty Fuel Rod')}: Steel Sheet, Glass, Steel Sheet in a column.\n2. Add 3 Uranium Ingots: {H('Uranium Fuel Rod')}.\n3. Burn it in a reactor: {H('Depleted Fuel Rod')}.\n4. Centrifuge it: {PURP('Plutonium Nuggets')}. 9 = 1 ingot.",
    # 14 small reactor
    f"{H('NUCLEAR REACTOR')}\n\nCircuit Board in the middle, Steel Sheets on the 4 sides, Lead Blocks in the 4 corners.\n\nHolds 4 Uranium Fuel Rods, up to 150 FE/t each.",
    # 15
    f"{H('RUNNING IT')}\n\n▲ pulls the control rods out: more power, more heat.\n▼ pushes them in.\n{RED('SCRAM')} drops them all in at once.\n\nWater touching the reactor cools it. At 70% heat the alarm sounds. At 100% it {RED('melts down')}.",
    # 16 large reactor
    f"{H('LARGE REACTOR')}\nA 5x5x5 pool reactor: up to 9 fuel rods and a {BLUE('Cherenkov blue glow')}.\n\nYou need:\n- Large Reactor Controller\n- Reactor Casing\n- Reactor Glass\n- 1 to 9 Fuel Assemblies\n- Water buckets",
    # 17
    f"{H('PARTS')}\n\n{H('Reactor Casing')} (makes 8): Steel Plates and Lead Ingots round Reinforced Concrete.\n{H('Reactor Glass')} (makes 4): 4 Glass round a Lead Ingot.\n{H('Fuel Assembly')}: Iron Bars and Steel Sheets round an Empty Fuel Rod.",
    # 18
    f"{H('CONTROLLER')}\n\nNuclear Reactor in the middle, Steel Sheets on the 4 sides, Circuit Boards in the 4 corners.\n\n{GREY('It runs the whole reactor: fuel rods go in here.')}",
    # 19
    f"{H('THE SHELL')}\n\nBuild a hollow 5x5x5 cube.\n{H('Edges & corners')}: Reactor Casing only.\n{H('Walls')}: Casing or Reactor Glass {GREY('(see the glow)')}.\n\nThe {H('Controller')} goes in the middle of one wall, screen facing out.",
    # 20
    f"{H('THE CORE')}\n\nThe inside is 3x3x3. Put {H('Fuel Assemblies')} in it: each one lets one fuel rod work.\n\nFill every other space with {BLUE('water source')} blocks.\n\n{GREY('Floor, walls, assemblies, water, then the roof.')}",
    # 21
    f"{H('MIDDLE LAYER')}\n{GREY('(seen from above)')}\n\n C C C C C\n C F F F C\n X F F F C\n C F F F C\n C C C C C\n\nC casing or glass\nF fuel assembly\nX controller\n{GREY('Layers above and below: water.')}",
    # 22
    f"{H('START IT UP')}\n\nPut up to 9 Uranium Fuel Rods in the Controller. {GREEN('Green lamp')} = vessel complete; if not, a message says which block is wrong.\n\nPull rods out with ▲ step by step and watch the heat.",
    # 23 bomb parts
    f"{H('EXPLOSIVES')}\n\n{H('HE Charge')} (makes 2): TNT + Sulfur + Gunpowder.\n{H('Explosive Lens')}: 4 HE Charges round a Lead Sheet.\n{H('Detonator')}: Copper, Redstone, Copper over an Iron Ingot.\n{H('Solid Propellant')}: 2 Gunpowder, Sulfur, Coal.",
    # 24
    f"{H('MISSILE PARTS')}\n\n{H('Missile Casing')}: 3 Titanium Sheets in a column.\n{H('Motor')}: Steel Sheets round Solid Propellant.\n{H('Guidance')}: Titanium Sheets and Circuits round a Compass.\n{H('HE Warhead')}: Steel Sheets and 2 HE Charges.",
    # 25
    f"{H('NUCLEAR CORES')}\n{GREEN('U-235 Core')}: 4 U-235 Ingots round a Lead Sheet.\n\n{PURP('Plutonium Core')}: 4 Plutonium Ingots round a Beryllium Ingot.\n\n{H('Reflector')}: 4 Beryllium Ingots.\n{RED('Cores are very radioactive!')}",
    # 26 the bomb
    f"{H('GUN-TYPE')}\n{GREY('(for the Tactical Nuke)')}\n\nU-235 Core in the middle, HE Charge above, Detonator below, 6 Steel Sheets down both sides.\n\n{GREY('Fires one piece of uranium into another.')}",
    # 27
    f"{H('IMPLOSION')}\n{GREY('(for the Nuclear Missile)')}\n\nPlutonium Core in the middle, Neutron Reflector above, Detonator below, 6 Explosive Lenses down both sides.\n\n{GREY('Six Explosive Lenses crush the plutonium core.')}",
    # 28 missiles
    f"{H('MISSILES')}\n{H('Cruise Missile')}: HE Warhead on top, Guidance Computer in the middle with a Missile Casing each side, Rocket Motor below.\n\nUpgrade a Cruise Missile into Incendiary, Cluster, Thermobaric, Smoke or a Bunker Buster.",
    # 29
    f"{H('NUCLEAR MISSILES')}\n{H('Tactical Nuke')}: Gun-type Assembly on top, then Guidance and then Rocket Motor, each between 2 Missile Casings.\n\n{H('Nuclear Missile')}: Implosion Assembly, then Guidance, each between 2 Casings; bottom row Motor, Casing, Motor.",
    # 30 launching
    f"{H('LAUNCHERS')}\n\n{H('Missile Launcher')}: small missiles.\n{H('Launch Pad')}: 5x5, needs a clear 5x5 area. The Tactical Nuke and Nuclear Missile only fly from a pad.\n\nRight-click a launcher or pad with a missile to load it.",
    # 31
    f"{H('STRIKE CONTROL')}\n\nThe launch console, 3 blocks wide.\n\n{H('Link')}: Circuit + Redstone + Iron Ingot.\nCrouch + right-click a launcher or pad with the Link, then crouch + right-click the Strike Control.\n{GREY('Link as many as you like.')}",
    # 32
    f"{H('FIRE!')}\n\nOpen the Strike Control.\n1. Pick a launcher, or {H('SALVO')}.\n2. Click the map, or type X Z and press SET.\n3. Press {RED('LAUNCH')}.\n\nIt climbs above the clouds, then dives on the target.",
    # 33 doors
    f"{H('BUNKER DOORS')}\n\n{H('Vault Door')}: 5x5 cog door.\n{H('Sliding Blast Door')}: 5x4.\n{H('Bunker Hatch')}: 3x3 floor hatch.\n\nOpen them by hand or with redstone. Build your bunker deep, out of concrete and steel.",
    # 34 survive
    f"{H('WHEN IT DROPS')}\n\nGet underground. The shockwave and sound arrive after the flash.\n\nFallout lingers: wear Hazmat, check the Geiger Counter, take RadAway.\n\n{GREY('Good luck. - D4V1D-X')}",
]
assert len(PAGES) == 34, len(PAGES)
for i, p in enumerate(PAGES):
    assert len(p) < 330, (i + 1, len(p))

L = json.load(open(A + 'lang/en_us.json'))
for i, p in enumerate(PAGES):
    L[f'guide.cataclysmx.p{i + 1}'] = p
L.update({
    'item.cataclysmx.field_manual': 'CATACLYSM Field Manual',
    'tooltip.cataclysmx.field_manual': 'How to build power, reactors and nukes, and launch them',
    'block.cataclysmx.large_reactor': 'Large Reactor Controller',
    'block.cataclysmx.reactor_casing': 'Reactor Casing',
    'block.cataclysmx.reactor_glass': 'Reactor Glass',
    'block.cataclysmx.fuel_assembly': 'Fuel Assembly',
    'container.cataclysmx.large_reactor': 'Large Reactor',
    'tooltip.cataclysmx.large_reactor': 'Middle of one wall of a 5x5x5 vessel. Up to 9 fuel rods.',
    'tooltip.cataclysmx.fuel_assembly': 'Goes in the flooded core of a Large Reactor',
    'message.cataclysmx.large_reactor': 'Heat %s  |  Control rods %s/10  |  %s FE/t  |  %s assemblies, %s water',
    'gui.cataclysmx.not_formed': 'NOT FORMED',
    'gui.cataclysmx.not_formed_tip': 'Vessel incomplete: the message above your hotbar says which block is wrong',
    'gui.cataclysmx.formed': 'Vessel complete',
    'gui.cataclysmx.large_core': '%s fuel assemblies, %s water',
})
json.dump(L, open(A + 'lang/en_us.json', 'w'), indent=2, ensure_ascii=False)


def w(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    json.dump(obj, open(path, 'w'), indent=2)


# ---------------- models and blockstates
w(A + 'models/block/reactor_casing.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'cataclysmx:block/reactor_casing'}})
w(A + 'models/block/reactor_glass.json', {'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:translucent',
                                          'textures': {'all': 'cataclysmx:block/reactor_glass'}})
for on in (False, True):
    sfx = '_on' if on else ''
    w(A + f'models/block/large_reactor{sfx}.json', {'parent': 'minecraft:block/orientable', 'textures': {
        'top': 'cataclysmx:block/reactor_casing', 'side': 'cataclysmx:block/reactor_casing', 'front': f'cataclysmx:block/large_reactor_front{sfx}'}})
    rod = 'cataclysmx:block/fuel_rod_glow' if on else 'cataclysmx:block/fuel_rod'
    glow = {'forge_data': {'block_light': 15, 'sky_light': 15}} if on else {}

    def faces(tex, uv=None, extra=None):
        f = {}
        for d in ('north', 'south', 'east', 'west', 'up', 'down'):
            f[d] = {'texture': tex}
            if extra:
                f[d].update(extra)
        return f

    elements = [
        {'from': [0, 0, 0], 'to': [16, 2, 16], 'faces': faces('#frame')},
        {'from': [0, 14, 0], 'to': [16, 16, 16], 'faces': faces('#frame')},
    ]
    for (x, z) in ((2, 2), (7, 2), (12, 2), (2, 7), (7, 7), (12, 7), (2, 12), (7, 12), (12, 12)):
        elements.append({'from': [x, 2, z], 'to': [x + 2, 14, z + 2], 'faces': faces('#rod', extra=glow)})
    for x in (0, 15):  # corner posts
        for z in (0, 15):
            elements.append({'from': [x, 2, z], 'to': [x + 1, 14, z + 1], 'faces': faces('#frame')})
    w(A + f'models/block/fuel_assembly{sfx}.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'ambientocclusion': False,
                                                    'textures': {'particle': 'cataclysmx:block/fuel_assembly', 'frame': 'cataclysmx:block/fuel_assembly', 'rod': rod},
                                                    'elements': elements})

w(A + 'blockstates/reactor_casing.json', {'variants': {'': {'model': 'cataclysmx:block/reactor_casing'}}})
w(A + 'blockstates/reactor_glass.json', {'variants': {'': {'model': 'cataclysmx:block/reactor_glass'}}})
v = {}
for on in (False, True):
    for wl in (False, True):
        v[f'active={str(on).lower()},waterlogged={str(wl).lower()}'] = {'model': 'cataclysmx:block/fuel_assembly' + ('_on' if on else '')}
w(A + 'blockstates/fuel_assembly.json', {'variants': v})
v = {}
for on in (False, True):
    for f, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        e = {'model': 'cataclysmx:block/large_reactor' + ('_on' if on else '')}
        if y:
            e['y'] = y
        v[f'active={str(on).lower()},facing={f}'] = e
w(A + 'blockstates/large_reactor.json', {'variants': v})

for n in ('reactor_casing', 'reactor_glass', 'large_reactor', 'fuel_assembly'):
    w(A + f'models/item/{n}.json', {'parent': f'cataclysmx:block/{n}'})
w(A + 'models/item/field_manual.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'cataclysmx:item/field_manual'}})

# ---------------- loot, tags, recipes
for n in ('reactor_casing', 'reactor_glass', 'large_reactor', 'fuel_assembly'):
    w(D + f'cataclysmx/loot_tables/blocks/{n}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'cataclysmx:{n}'}],
                                                                                          'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
for tag, names in (('mineable/pickaxe', ['reactor_casing', 'reactor_glass', 'large_reactor', 'fuel_assembly']),
                   ('needs_iron_tool', ['reactor_casing', 'large_reactor', 'fuel_assembly'])):
    p = D + f'minecraft/tags/blocks/{tag}.json'
    t = json.load(open(p)) if os.path.exists(p) else {'replace': False, 'values': []}
    for n in names:
        if f'cataclysmx:{n}' not in t['values']:
            t['values'].append(f'cataclysmx:{n}')
    w(p, t)

R = D + 'cataclysmx/recipes/'
item = lambda i: {'item': i if ':' in i else f'cataclysmx:{i}'}
w(R + 'reactor_casing.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['PLP', 'LCL', 'PLP'],
                              'key': {'P': item('steel_plate'), 'L': item('lead_ingot'), 'C': item('reinforced_concrete')},
                              'result': {'item': 'cataclysmx:reactor_casing', 'count': 8}})
w(R + 'reactor_glass.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': [' G ', 'GLG', ' G '],
                             'key': {'G': item('minecraft:glass'), 'L': item('lead_ingot')}, 'result': {'item': 'cataclysmx:reactor_glass', 'count': 4}})
w(R + 'fuel_assembly.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['BSB', 'BRB', 'BSB'],
                             'key': {'B': item('minecraft:iron_bars'), 'S': item('steel_sheet'), 'R': item('empty_fuel_rod')},
                             'result': {'item': 'cataclysmx:fuel_assembly'}})
w(R + 'large_reactor.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['CSC', 'SRS', 'CSC'],
                             'key': {'C': item('circuit_board'), 'S': item('steel_sheet'), 'R': item('nuclear_reactor')},
                             'result': {'item': 'cataclysmx:large_reactor'}})
w(R + 'field_manual.json', {'type': 'minecraft:crafting_shapeless', 'category': 'misc',
                            'ingredients': [item('minecraft:book'), item('raw_uranium')], 'result': {'item': 'cataclysmx:field_manual'}})
print('manual pages', len(PAGES), 'and large reactor assets written')

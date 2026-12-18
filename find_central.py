with open('src/ui/mod.rs', 'r') as f:
    lines = f.readlines()
in_central = False
for i, line in enumerate(lines, 1):
    if 'CentralPanel' in line and 'show' in line:
        in_central = True
        print(f'Line {i}: {line.strip()}')
    if in_central and line.strip().endswith('});'):
        print(f'  -> Found closing at line {i}: {line.strip()}')
        in_central = False
    if in_central and i > 400:
        print(f'Line {i}: {line.strip()}')
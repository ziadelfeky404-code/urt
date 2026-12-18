with open('src/ui/mod.rs', 'r') as f:
    content = f.read()
open_count = content.count('{')
close_count = content.count('}')
print(f'Open: {open_count}, Close: {close_count}, Diff: {open_count - close_count}')
lines = content.split('\n')
balance = 0
for i, line in enumerate(lines, 1):
    balance += line.count('{') - line.count('}')
    if balance < 0:
        print(f'Line {i}: negative balance {balance}: {line.strip()}')
    if i > 170 and i < 180:
        print(f'Line {i}: balance={balance}: {line.strip()}')
    if i > 415 and i < 425:
        print(f'Line {i}: balance={balance}: {line.strip()}')
print(f'Final balance: {balance}')
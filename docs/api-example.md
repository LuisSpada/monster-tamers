# API example: from registration to battle

A complete walkthrough of the public API through the Gateway, from creating an
account to winning the first battle. The responses below were captured from a
local installation; ids, stats and battle events differ on every run.

Start the application as described in the root [README.md](../README.md#get-started)
and run the commands from the repository root. `--cacert` trusts the local
development CA without installing it; on Windows use `curl.exe` and
`` ` `` instead of `\` for line breaks.

```bash
export API=https://localhost:8080/api
export CA=infrastructure/runtime/tls/ca.crt
```

## 1. Start registration

```bash
curl --cacert $CA -X POST $API/auth/registrations \
  -H 'Content-Type: application/json' \
  -d '{"email":"tamer@example.com","password":"Secret123!","confirmPassword":"Secret123!"}'
```

`202 Accepted`

```json
{"registrationId":"b354b92c-f031-45c2-b820-8838eb0bfa14"}
```

```bash
export REGISTRATION_ID=b354b92c-f031-45c2-b820-8838eb0bfa14
```

## 2. Read the confirmation code

With `MAIL_MODE=logging` the code is written to the Auth Service log instead of
being emailed:

```bash
docker compose -f backend/compose.yaml logs auth-service | grep "confirmation code"
```

```text
Your Monster Tamers confirmation code is: 578523
```

## 3. Confirm registration

```bash
curl --cacert $CA -X POST $API/auth/registrations/$REGISTRATION_ID/confirmation \
  -H 'Content-Type: application/json' \
  -d '{"code":"578523"}'
```

`201 Created`, no body. The account exists now; the player profile and three
starter monsters are created in the background within a few seconds.

## 4. Log in

```bash
curl --cacert $CA -X POST $API/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"tamer@example.com","password":"Secret123!"}'
```

`200 OK`, sets the HttpOnly `refresh_token` cookie

```json
{"accessToken":"eyJhbGciOiJIUzI1NiJ9..."}
```

```bash
export TOKEN=eyJhbGciOiJIUzI1NiJ9...
```

## 5. List the starter monsters

```bash
curl --cacert $CA $API/monsters -H "Authorization: Bearer $TOKEN"
```

`200 OK`, shortened to one of the three monsters

```json
[
  {
    "id": "f25d0fea-867b-433b-99cc-bce62404de7e",
    "name": "Sly Raccoon",
    "monsterClass": "Trickster",
    "level": 1,
    "xp": 0,
    "xpToNext": 100,
    "pendingPoints": 0,
    "talent": 98,
    "stats": {"strength": 8, "hp": 83, "accuracy": 69, "agility": 59},
    "skill": {"name": "Smoke Bomb", "description": "Lowers the accuracy of an enemy."},
    "trait": {"name": "Lucky", "description": "Sometimes dodges an attack completely."},
    "upgrades": [],
    "avatarVariant": 0,
    "obtainedAt": "2026-12-07T03:05:41.118119Z"
  }
]
```

An empty list right after registration means the starter monsters are still
being created; repeat the request after a few seconds.

## 6. Save the team

Up to three of your own monsters, in battle order:

```bash
curl --cacert $CA -X PUT $API/monsters/team \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"monsterIds":["f25d0fea-867b-433b-99cc-bce62404de7e","e0ac34a2-353e-4f64-9c99-c0402acd3fa8","956ff476-de0f-4ba6-974b-87bd71631177"]}'
```

`200 OK`

```json
{"monsterIds":["f25d0fea-867b-433b-99cc-bce62404de7e","e0ac34a2-353e-4f64-9c99-c0402acd3fa8","956ff476-de0f-4ba6-974b-87bd71631177"]}
```

## 7. Choose an encounter

```bash
curl --cacert $CA $API/encounters -H "Authorization: Bearer $TOKEN"
```

`200 OK`, shortened to the first encounter; the others are `locked` until the
previous one is cleared

```json
[
  {
    "id": "00000000-0000-0000-0000-000000000001",
    "order": 1,
    "name": "Meadow Scouts",
    "description": "A pack of curious scouts patrols the sunny meadow. A gentle first test for new tamers.",
    "status": "available",
    "isFinalBoss": false,
    "eggChance": 20,
    "rewardClasses": ["Fighter", "Trickster"],
    "opponents": [
      {"id": "10000000-0000-0000-0000-000000000001", "name": "Meadow Pup", "monsterClass": "Fighter", "level": 1, "avatarVariant": 0},
      {"id": "10000000-0000-0000-0000-000000000002", "name": "Field Mouse", "monsterClass": "Trickster", "level": 1, "avatarVariant": 0}
    ]
  }
]
```

## 8. Battle

```bash
curl --cacert $CA -X POST $API/encounters/00000000-0000-0000-0000-000000000001/battles \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"monsterIds":["f25d0fea-867b-433b-99cc-bce62404de7e","e0ac34a2-353e-4f64-9c99-c0402acd3fa8","956ff476-de0f-4ba6-974b-87bd71631177"]}'
```

`200 OK`, shortened to the first and last of 33 events

```json
{
  "id": "ec7f9f61-048d-4655-89cf-4b361247f74a",
  "encounterId": "00000000-0000-0000-0000-000000000001",
  "encounterName": "Meadow Scouts",
  "finalBoss": false,
  "playedAt": "2026-12-07T03:05:56.209824509Z",
  "outcome": "victory",
  "rounds": 7,
  "participants": [
    {"monsterId": "f25d0fea-867b-433b-99cc-bce62404de7e", "name": "Sly Raccoon", "monsterClass": "Trickster", "level": 1},
    {"monsterId": "e0ac34a2-353e-4f64-9c99-c0402acd3fa8", "name": "Wily Weasel", "monsterClass": "Trickster", "level": 1},
    {"monsterId": "956ff476-de0f-4ba6-974b-87bd71631177", "name": "Wily Weasel", "monsterClass": "Trickster", "level": 1}
  ],
  "rewards": {
    "egg": null,
    "xp": [
      {"monsterId": "f25d0fea-867b-433b-99cc-bce62404de7e", "name": "Sly Raccoon", "xpGained": 39},
      {"monsterId": "e0ac34a2-353e-4f64-9c99-c0402acd3fa8", "name": "Wily Weasel", "xpGained": 41},
      {"monsterId": "956ff476-de0f-4ba6-974b-87bd71631177", "name": "Wily Weasel", "xpGained": 42}
    ],
    "levelUps": []
  },
  "events": [
    {"id": "67dc57ce-67d1-3619-969a-aa67d001de30", "round": 1, "side": "player", "kind": "damage", "message": "Sly Raccoon dealt 8 damage to Meadow Pup."},
    {"id": "d6ca7149-fb74-3998-85dd-fd570f260fc9", "round": 7, "side": "player", "kind": "info", "message": "Your team won the battle."}
  ]
}
```

The victory clears the encounter and unlocks the next one. The battle is saved
and can be read again from the history:

```bash
curl --cacert $CA $API/encounters/battles -H "Authorization: Bearer $TOKEN"
curl --cacert $CA $API/encounters/battles/ec7f9f61-048d-4655-89cf-4b361247f74a -H "Authorization: Bearer $TOKEN"
```

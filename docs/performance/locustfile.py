import csv
import os
import random
import time
from itertools import cycle

from locust import HttpUser, between, task

ACCOUNTS_FILE = os.environ.get("ACCOUNTS_FILE", os.path.join(os.path.dirname(__file__), "accounts.csv"))
CA_FILE = os.environ.get("CA_FILE", "/run/tls/ca.crt")

with open(ACCOUNTS_FILE, newline="") as accounts_file:
    ACCOUNTS = cycle(list(csv.DictReader(accounts_file)))


class Player(HttpUser):
    wait_time = between(1, 3)

    def on_start(self):
        self.client.verify = CA_FILE
        account = next(ACCOUNTS)

        response = self.client.post("/api/auth/login", json={"email": account["email"], "password": account["password"]})
        response.raise_for_status()
        self.client.headers["Authorization"] = f"Bearer {response.json()['accessToken']}"

        self.team = self.wait_for_starter_monsters()[:3]
        self.client.put("/api/monsters/team", json={"monsterIds": self.team})

    def wait_for_starter_monsters(self):
        for _ in range(30):
            monsters = self.client.get("/api/monsters").json()
            if monsters:
                return [monster["id"] for monster in monsters]
            time.sleep(2)
        raise RuntimeError("starter monsters did not arrive within 60 seconds")

    @task(4)
    def view_collection(self):
        self.client.get("/api/monsters")

    @task(3)
    def view_encounters(self):
        self.client.get("/api/encounters")

    @task(2)
    def view_history(self):
        self.client.get("/api/encounters/battles")

    @task(2)
    def view_profile(self):
        self.client.get("/api/players/me")
        self.client.get("/api/players/me/progress")

    @task(1)
    def edit_team(self):
        self.client.get("/api/monsters/team")
        random.shuffle(self.team)
        self.client.put("/api/monsters/team", json={"monsterIds": self.team})

    @task(1)
    def play_battle(self):
        encounters = self.client.get("/api/encounters").json()
        playable = [encounter for encounter in encounters if encounter["status"] in ("available", "cleared")]
        encounter = next((e for e in playable if e["status"] == "available"), playable[-1])

        self.client.post(
            f"/api/encounters/{encounter['id']}/battles",
            json={"monsterIds": self.team},
            name="/api/encounters/[encounterId]/battles",
        )

    @task(1)
    def refresh_session(self):
        response = self.client.post("/api/auth/refresh")
        if response.ok:
            self.client.headers["Authorization"] = f"Bearer {response.json()['accessToken']}"

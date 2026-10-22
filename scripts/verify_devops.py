#!/usr/bin/env python3
"""Verification statique de la coherence DevOps du projet.

Le script ne remplace pas `docker compose config` ni `kubectl apply --dry-run` :
il verifie sans Docker les points qui cassent le plus souvent un deploiement :

- Dockerfile : portees des ARG, chemin du jar, port expose ;
- Compose : modules construits, images, ports, reseau, dependances, variables ;
- Kubernetes : images, ports des conteneurs et des sondes, selecteurs de Service,
  ConfigMap, volumes de workers, ressources kustomize ;
- coherence croisee avec les `application.yml` (ports et variables d'environnement).

Usage : python scripts/verify_devops.py
Code retour : 0 si tout est coherent, 1 sinon.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path
from typing import Any

try:
    import yaml
except ImportError:  # pragma: no cover - message explicite pour l'utilisateur
    print("PyYAML est requis : python -m pip install pyyaml")
    sys.exit(2)

ROOT = Path(__file__).resolve().parents[1]

APP_MODULES = [
    "philosopher-service",
    "monitor-service",
    "supervisor-service",
    "coordination-service",
    "graph-service",
]

PLACEHOLDER = re.compile(r"\$\{([A-Z0-9_]+)(?::[^}]*)?\}")
PORT_PLACEHOLDER = re.compile(r"^\$\{[A-Z0-9_]+:(\d+)\}$")
URL = re.compile(r"^https?://([A-Za-z0-9_.-]+):(\d+)")

NAMESPACED_KINDS = {"Deployment", "StatefulSet", "Service", "ConfigMap"}

checks = 0
errors: list[str] = []
verbose = "--verbose" in sys.argv or "-v" in sys.argv


def ok(message: str) -> None:
    global checks
    checks += 1
    if verbose:
        print(f"  [OK]     {message}")


def fail(message: str) -> None:
    errors.append(message)
    print(f"  [ERREUR] {message}")


def expect(condition: bool, message: str) -> None:
    if condition:
        ok(message)
    else:
        fail(message)


def load_yaml(path: Path) -> Any:
    with path.open(encoding="utf-8") as handle:
        return yaml.safe_load(handle)


def load_yaml_all(path: Path) -> list[dict[str, Any]]:
    with path.open(encoding="utf-8") as handle:
        return [doc for doc in yaml.safe_load_all(handle) if doc]


def module_port(module: str) -> int | None:
    """Port HTTP declare dans le application.yml du module."""
    path = ROOT / module / "src" / "main" / "resources" / "application.yml"
    if not path.exists():
        return None
    document = load_yaml(path)
    value = (document.get("server") or {}).get("port")
    if isinstance(value, int):
        return value
    if isinstance(value, str):
        match = PORT_PLACEHOLDER.match(value)
        if match:
            return int(match.group(1))
        if value.isdigit():
            return int(value)
    return None


def env_placeholders() -> set[str]:
    """Variables explicitement lues par les application.yml."""
    names: set[str] = set()
    for module in APP_MODULES:
        path = ROOT / module / "src" / "main" / "resources" / "application.yml"
        if path.exists():
            names.update(PLACEHOLDER.findall(path.read_text(encoding="utf-8")))
    return names


def project_version() -> str:
    """Version du projet, et non celle du parent Spring Boot."""
    text = (ROOT / "pom.xml").read_text(encoding="utf-8")
    match = re.search(
        r"<artifactId>dining-philosophers-microservices</artifactId>\s*<version>([^<]+)</version>",
        text,
    )
    return match.group(1) if match else "1.0.0"


def split_ports(service: dict[str, Any]) -> list[int]:
    """Ports conteneur declares par un service Compose (format hote:conteneur)."""
    result: list[int] = []
    for entry in service.get("ports") or []:
        text = str(entry)
        container = text.rsplit(":", 1)[-1].split("/")[0]
        if container.isdigit():
            result.append(int(container))
    return result


def check_dockerfile(version: str) -> None:
    print("\nDockerfile")
    path = ROOT / "Dockerfile"
    if not path.exists():
        fail("Dockerfile absent")
        return
    text = path.read_text(encoding="utf-8")
    stages = text.count("FROM ")

    ok(f"Dockerfile present ({stages} stages)")
    expect(text.count("ARG MODULE") >= stages,
           "ARG MODULE re-declare dans chaque stage qui l'utilise")
    expect(text.count("ARG PORT") >= 2,
           "ARG PORT re-declare dans le stage d'execution")
    expect(text.count("ARG MODULE") >= 3,
           "ARG MODULE disponible dans le build et dans l'image finale")
    expect('-pl "${MODULE}"' in text,
           "le build Maven cible le module via ${MODULE}")
    expect(f"${{MODULE}}/target/${{MODULE}}-{version}.jar" in text,
           f"le jar copie correspond a la version {version}")
    expect("EXPOSE ${PORT}" in text,
           "le port expose est parametre par ARG PORT")
    expect("-DskipTests package" in text,
           "les tests ne sont pas rejoues pendant le build de l'image")


def check_compose(version: str, placeholders: set[str]) -> None:
    print("\nDocker Compose")
    path = ROOT / "docker-compose.yml"
    if not path.exists():
        fail("docker-compose.yml absent")
        return
    document = load_yaml(path)
    services: dict[str, Any] = document.get("services") or {}
    ok(f"YAML valide, {len(services)} services declares")

    expect(document.get("name") == "dining-philosophers",
           "nom de projet explicite (dining-philosophers)")
    expect(document.get("networks", {}).get("dining", {}).get("driver") == "bridge",
           "reseau bridge 'dining' declare")

    built_modules: set[str] = set()
    host_ports: dict[int, str] = {}

    for name, service in services.items():
        build = service.get("build") or {}
        args = build.get("args") or {}
        module = args.get("MODULE")

        if build:
            expect((ROOT / str(module) / "pom.xml").exists(),
                   f"{name} : le module Maven '{module}' existe")
            expect(build.get("context") == ".",
                   f"{name} : contexte de build a la racine")
            expect(service.get("image") == f"dining/{module}:{version}",
                   f"{name} : image dining/{module}:{version}")
            built_modules.add(str(module))

            expected_port = module_port(str(module))
            declared = split_ports(service)
            if expected_port is not None and declared:
                expect(declared == [expected_port],
                       f"{name} : port publie {declared} = port Spring {expected_port}")
            expect(int(args.get("PORT", -1)) == expected_port,
                   f"{name} : ARG PORT ({args.get('PORT')}) = port Spring ({expected_port})")

        if "latest" in str(service.get("image", "")):
            fail(f"{name} : l'image ne doit pas utiliser le tag 'latest'")
        else:
            ok(f"{name} : tag d'image fige")

        for target in service.get("depends_on") or []:
            dependency = target if isinstance(target, str) else next(iter(target))
            expect(dependency in services,
                   f"{name} : dependance '{dependency}' existe")

        networks = service.get("networks") or []
        expect("dining" in networks,
               f"{name} : rattache au reseau 'dining'")

        expected_port = module_port(str(module)) if module else None
        for key, value in (service.get("environment") or {}).items():
            if key.startswith(("APP_", "SPRING_", "ZOO_", "KAFKA_")):
                # Binding relaxe Spring ou variable d'infrastructure : accepte.
                continue
            expect(key in placeholders,
                   f"{name} : variable {key} lue par un application.yml")

            match = URL.match(str(value))
            if match:
                host, port = match.group(1), int(match.group(2))
                if host in services:
                    target_module = ((services[host].get("build") or {}).get("args") or {}).get("MODULE")
                    target_port = module_port(str(target_module)) if target_module else None
                    if target_port is not None:
                        expect(port == target_port,
                               f"{name} : URL {host}:{port} alignee sur le port {target_port}")
                elif host.startswith("philosopher-"):
                    fail(f"{name} : l'hote '{host}' n'est pas un service Compose")
                if host.startswith("philosopher-") or host in {"monitor", "supervisor",
                                                               "coordination", "graph-master"}:
                    ok(f"{name} : URL interne {host}:{port}")

        for entry in service.get("ports") or []:
            text = str(entry)
            published = text.split(":", 1)[0]
            if published.isdigit():
                if int(published) in host_ports:
                    fail(f"{name} : port hote {published} deja utilise par "
                         f"{host_ports[int(published)]}")
                else:
                    host_ports[int(published)] = name

    for module in APP_MODULES:
        expect(module in built_modules,
               f"le module {module} est construit par Compose")


def check_kubernetes(version: str, placeholders: set[str]) -> None:
    print("\nKubernetes")
    directory = ROOT / "k8s"
    if not directory.exists():
        fail("repertoire k8s absent")
        return

    documents: list[dict[str, Any]] = []
    for path in sorted(directory.glob("*.yaml")):
        try:
            documents.extend(load_yaml_all(path))
            ok(f"{path.name} : YAML valide")
        except yaml.YAMLError as error:
            fail(f"{path.name} : YAML invalide ({error})")

    services: dict[str, dict[str, Any]] = {}
    workloads: list[dict[str, Any]] = []
    config_maps: dict[str, dict[str, Any]] = {}

    for document in documents:
        kind = document.get("kind")
        name = (document.get("metadata") or {}).get("name")
        if kind == "Kustomization":
            continue
        if not name:
            fail(f"ressource {kind} sans metadata.name")
            continue
        if kind in NAMESPACED_KINDS:
            expect(document.get("metadata", {}).get("namespace") == "dining",
                   f"{kind}/{name} : namespace dining")
        if kind == "Service":
            services[name] = document
        elif kind in {"Deployment", "StatefulSet"}:
            workloads.append(document)
        elif kind == "ConfigMap":
            config_maps[name] = document

    ok(f"{len(services)} Services, {len(workloads)} workloads, "
       f"{len(config_maps)} ConfigMap")

    service_ports = {
        name: [port.get("port") for port in (spec.get("spec", {}).get("ports") or [])]
        for name, spec in services.items()
    }
    for name, spec in services.items():
        selector = (spec.get("spec") or {}).get("selector") or {}
        matched = [
            workload for workload in workloads
            if all(
                ((workload.get("spec") or {}).get("template", {})
                 .get("metadata", {}).get("labels") or {}).get(key) == value
                for key, value in selector.items()
            )
        ]
        expect(bool(matched), f"Service/{name} : selecteur {selector} resolu")
        for port in (spec.get("spec") or {}).get("ports") or []:
            expect(port.get("targetPort") == port.get("port"),
                   f"Service/{name} : targetPort=port ({port.get('port')})")

    for workload in workloads:
        kind = workload.get("kind")
        name = workload["metadata"]["name"]
        spec = (workload.get("spec") or {}).get("template", {}).get("spec", {})
        containers = spec.get("containers") or []
        expect(len(containers) == 1, f"{kind}/{name} : un seul conteneur")
        if not containers:
            continue
        container = containers[0]
        image = str(container.get("image", ""))
        is_app = image.startswith("dining/")
        module = image.removeprefix("dining/").split(":", 1)[0]
        if is_app:
            expect(module in APP_MODULES,
                   f"{kind}/{name} : image rattachee a un module connu")
            expect(image.endswith(f":{version}"),
                   f"{kind}/{name} : tag d'image fige ({image})")
        else:
            ok(f"{kind}/{name} : image d'infrastructure {image}")
        expect(not image.endswith(":latest"),
               f"{kind}/{name} : pas de tag 'latest'")

        expected_port = module_port(module) if is_app and module in APP_MODULES else None
        ports = [port.get("containerPort") for port in container.get("ports") or []]
        if expected_port is not None:
            expect(ports == [expected_port],
                   f"{kind}/{name} : containerPort {ports} = port Spring {expected_port}")

        for probe_name in ("readinessProbe", "livenessProbe"):
            probe = container.get(probe_name) or {}
            http_get = probe.get("httpGet") or {}
            if http_get and expected_port is not None:
                expect(http_get.get("port") == expected_port,
                       f"{kind}/{name} : sonde {probe_name} sur le port {expected_port}")
                expect(http_get.get("path") == "/actuator/health",
                       f"{kind}/{name} : sonde {probe_name} sur /actuator/health")

        for entry in container.get("env") or []:
            key = entry.get("name", "")
            value = str(entry.get("value", ""))
            if key.startswith(("APP_", "SPRING_", "ZOO_", "KAFKA_")) or "valueFrom" in entry:
                continue
            expect(key in placeholders,
                   f"{kind}/{name} : variable {key} lue par un application.yml")
            match = URL.match(value)
            if match:
                host, port = match.group(1), int(match.group(2))
                base = host.split(".")[0]
                if base in services:
                    expect(port in service_ports[base],
                           f"{kind}/{name} : URL {host}:{port} alignee sur le Service")
                elif host.endswith(".graph-workers"):
                    expect("graph-workers" in services,
                           f"{kind}/{name} : Service headless graph-workers present")
                    expect(port in service_ports.get("graph-workers", []),
                           f"{kind}/{name} : port {port} expose par graph-workers")

    for name, config_map in config_maps.items():
        for key in (config_map.get("data") or {}):
            expect(key in placeholders or key.startswith(("APP_", "SPRING_", "KAFKA_")),
                   f"ConfigMap/{name} : variable {key} lue par un application.yml")

    kustomization = directory / "kustomization.yaml"
    if kustomization.exists():
        document = load_yaml(kustomization)
        expect(document.get("namespace") == "dining",
               "kustomization : namespace dining")
        for resource in document.get("resources") or []:
            expect((directory / resource).exists(),
                   f"kustomization : ressource '{resource}' existe")


def main() -> int:
    version = project_version()
    placeholders = env_placeholders()
    print(f"Verification DevOps du projet (version {version})")
    print(f"Variables lues par les application.yml : {', '.join(sorted(placeholders))}")

    check_dockerfile(version)
    check_compose(version, placeholders)
    check_kubernetes(version, placeholders)

    print("\n" + "-" * 60)
    if errors:
        print(f"{checks} controles OK, {len(errors)} erreur(s) :")
        for error in errors:
            print(f"  - {error}")
        return 1
    print(f"{checks} controles OK, aucune incoherence detectee.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

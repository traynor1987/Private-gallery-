# Shared policy, sourced by deployment entry points.
require_host() {
    local mode=$1 host=$2 engine=$3
    [[ "$engine" =~ ^([0-9]+)\.[0-9]+\.[0-9]+([+-][A-Za-z0-9.+-]+)?$ ]] || {
        echo 'Cannot establish Docker Engine version.' >&2; return 1;
    }
    local major=${BASH_REMATCH[1]}
    case "$mode" in
        legacy)
            [[ "$host" == ubuntu:24.10 && ( "$engine" == 27.5.1 || "$major" -ge 28 ) ]] || {
                echo 'Legacy local mode is restricted to reviewed Ubuntu 24.10 / Docker 27.5.1 or newer major.' >&2; return 1;
            }
            ;;
        production)
            [[ "$host" == ubuntu:24.04 || "$host" == ubuntu:26.04 ]] && [[ "$major" -ge 28 ]] || {
                echo 'Public deployment requires supported Ubuntu LTS and Docker Engine 28+.' >&2; return 1;
            }
            ;;
        staging)
            [[ "$major" -ge 28 ]] || {
                echo 'Published staging requires Engine 28+; use --legacy-local on Ubuntu 24.10.' >&2; return 1;
            }
            ;;
        *) return 1 ;;
    esac
}
host_preflight() {
    local mode=$1
    . /etc/os-release
    require_host "$mode" "${ID:-}:${VERSION_ID:-}" "$(docker version --format '{{.Server.Version}}')"
}
legacy_paid_preflight() {
    # Read resolved Compose configuration without printing settings or secrets.
    "${compose[@]}" config --format json | python3 legacy_config_check.py
}

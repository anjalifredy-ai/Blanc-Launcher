# Blanc relay

A tiny public relay (a [bore](https://github.com/ekzhang/bore) server) for your own VPS.
Blanc servers connect out to it and get a public `your-vps:port` address, so friends can join without any port forwarding.

1. Run `setup.sh` as root on the VPS (Ubuntu/Debian).
2. In your provider's firewall, allow TCP `7835` and `20000-29999`.
3. In Blanc, open a server's Settings and set **Relay** to your VPS address (IP or domain).

TCP only, which is all Java Edition needs.

# Private cellular network integration

## Goal

Allow LunzChat to use a private LTE/5G network (for example, a private APN/DNN with a
locally hosted LunzNet gateway) without replacing the existing BLE and Wi-Fi Aware
transports.

A private cellular deployment normally presents itself to Android as a cellular IP
network. The handset does not need a special radio API: it needs ordinary IP reachability
to a gateway hosted inside the private network.

## Important detection rule

Android's `TRANSPORT_CELLULAR` identifies the access transport, not the ownership or
privacy of the network. A public carrier connection and a private LTE/5G connection can
both report this transport. LunzChat must **never** label every cellular connection as
private or send private-network traffic to an arbitrary endpoint.

The first implementation slice adds `PrivateCellularNetworkMonitor`:

- passively observes cellular `Network` instances;
- does not change the device's default route;
- retains networks even when they do not advertise public Internet capability;
- exposes each network's `SocketFactory` so a later gateway client can bind its sockets;
- deliberately makes no claim that a network is private until a configured gateway has
  been authenticated and reached.

## Gateway architecture

```
LunzChat
  ├── existing BLE mesh
  ├── existing Wi-Fi Aware transport
  └── LunzNet cellular gateway client
         └── Android Network.socketFactory
                └── private LTE/5G APN or DNN
                       └── private IP backbone
                              └── LunzNet gateway service
```

The gateway protocol is a separate implementation step. It must define authenticated
device registration, packet framing/versioning, peer discovery, delivery acknowledgments,
replay protection, reconnect behavior, and store-and-forward. It must carry the existing
signed/encrypted LunzChat packet representation rather than inventing a second message
format. Direct device-to-device connectivity must not be assumed: private cellular cores
often isolate subscribers and route them only to approved services.

## Deployment prerequisites

1. A private LTE/5G operator or lab provides a SIM/eSIM profile and private APN/DNN.
2. The network routes handsets to a LunzNet gateway address without requiring public
   Internet access.
3. The gateway has a stable private address and a mutually authenticated TLS endpoint.
4. The gateway and client agree on a versioned packet protocol and identity binding.
5. The deployment owner confirms spectrum, service, equipment homologation, and
   authorization requirements with Anatel.

Anatel's private-network guidance describes authorized spectrum and technical conditions
for private deployments. See the official [Anatel guidance](https://www.gov.br/anatel/pt-br/assuntos/noticias/anatel-aprova-requisitos-para-redes-privativas/).

## Validation plan

- Test with a lab private APN that has no public Internet route.
- Confirm the app sees the cellular network but does not classify it as private solely
  from `TRANSPORT_CELLULAR`.
- Verify a gateway connection uses the selected `Network.socketFactory`.
- Verify public mobile data is never used as a silent fallback for a private-only endpoint.
- Exercise network loss, APN re-attach, gateway restart, duplicate packets, and queued
  delivery on physical devices.
- Run the existing BLE/Wi-Fi mesh regression and phone/watch interoperability suite.

## Current scope

This change is the Android network-discovery and socket-binding foundation only. It does
not yet implement the LunzNet gateway protocol, peer discovery over the gateway, or
message delivery through private cellular. Those require a protocol contract and a
gateway service that can be tested end to end.

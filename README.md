# LunzChat for Android

LunzChat é um app de mensageria descentralizada ponto a ponto com arquitetura de transporte dupla: malha Bluetooth local para comunicação offline e protocolo Nostr pela internet para alcance global. Sem contas, sem números de telefone, sem servidores centrais.

O LunzChat é baseado no [bitchat-android](https://github.com/permissionlesstech/bitchat-android) (domínio público), mantendo total compatibilidade de protocolo com a malha original.

## Veja em ação

<table>
  <tr>
    <th>Conversa mesh offline</th>
    <th>Selecionador de geohash</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/readme-mesh-chat.png" alt="Conversa mesh LunzChat com quatro pessoas, imagem, mensagens de voz e texto" width="360"/></td>
    <td><img src="docs/screenshots/readme-geohash-globe.png" alt="Seletor de localização geohash do LunzChat mostrando a Terra e a grade geohash" width="360"/></td>
  </tr>
</table>

## Licença

Este projeto é lançado em domínio público. Veja o arquivo [LICENSE](LICENSE.md) para detalhes.

## Funcionalidades

- **Arquitetura de Transporte Dupla**: malha Bluetooth LE para mensagens offline, relays Nostr para mensagens pela internet
- **Canais por Localização**: salas de chat geográficas usando coordenadas geohash sobre relays Nostr
- **Roteamento Inteligente de Mensagens**: escolhe automaticamente o melhor transporte, com fila e nova tentativa quando uma pessoa está inacessível
- **Criptografia Ponta a Ponta**: [Noise Protocol](https://noiseprotocol.org) (padrão XX, X25519 + ChaCha20-Poly1305) para mensagens privadas na malha
- **Rede Mesh Descentralizada**: descoberta automática de pessoas e retransmissão multi-salto por Bluetooth LE (máximo de 7 saltos)
- **Transporte Wi-Fi Aware**: malha local de maior banda em dispositivos compatíveis
- **Chats de Canal**: mensagens em grupo por tópico com proteção opcional por senha (Argon2id + AES-256-GCM)
- **Comandos Estilo IRC**: interface familiar com `/join`, `/msg`, `/who`
- **Suporte a Tor**: Tor (Arti) embutido para conexão privada à internet
- **Apagamento de Emergência**: três toques para limpar todos os dados na hora
- **Multiplataforma**: protocolo binário compatível com bitchat no iOS e macOS

## Arquitetura Técnica

### Rede Mesh Bluetooth (Offline)

- Conexão direta ponto a ponto dentro do alcance do Bluetooth, retransmissão multi-salto pelos dispositivos próximos
- Sessões Noise Protocol com sigilo futuro; identidades derivadas das chaves estáticas
- Formato binário compacto de pacotes com fragmentação, roteamento por TTL e deduplicação
- Duty cycling adaptativo e limites de conexão para eficiência de bateria
- Serviço em primeiro plano mantém a malha viva dentro dos limites de execução em segundo plano do Android

### Protocolo Nostr (Internet)

- Alcance global via relays públicos, canais de localização por geohash
- Mensagens privadas usam Nostr como reserva para favoritos mútuos quando a malha não está disponível
- Chaves efêmeras por área de geohash

### Stack Android

- Kotlin, Jetpack Compose (Material 3), MVVM
- Coroutines e Flow para toda a rede e estado
- Componentes principais: `MeshForegroundService` (conectividade persistente), `BluetoothMeshService` / `WifiAwareMeshService` (transportes), `UnifiedMeshService` (seleção de transporte), `NoiseSessionManager` (sessões de criptografia), `MessageRouter` (roteamento mesh/Nostr com fila de reenvio)

## Compilando

Requer Android Studio e o Android SDK (API 26+).

```bash
git clone https://github.com/SEU_USUARIO/LunzChat.git
cd LunzChat
./gradlew assembleDebug
```

Instalar em um dispositivo conectado:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

O app solicita permissões de Bluetooth, localização (necessária para scan BLE) e notificações em tempo de execução.

# GamePad Mapper

App Android (API 31+) que mostra botões flutuantes pretos/laranja por cima de jogos e
toca nas posições salvas por jogo.

## Como usar
1. Instale o APK e abra o app.
2. Toque em **Ativar serviço de acessibilidade** e ative o "GamePad Mapper".
3. Digite o pacote do jogo (ex: `com.exemplo.jogo`) e toque em **Criar perfil**.
4. Abra o jogo: os botões aparecem. Arraste cada um por cima do controle correspondente na tela.
5. Toque no 💾 para salvar as posições desse jogo.

## Build pelo GitHub Actions
Faça push para `main`/`master` (ou rode o workflow manualmente em **Actions**).
O APK debug fica disponível em **Actions → último run → Artifacts**.

## Toque rápido e contínuo
- **Toque rápido** no botão: envia um toque curto na posição dele no jogo.
- **Segurar** (mais de ~150 ms sem arrastar): envia toque contínuo enquanto o dedo estiver pressionado.
- **Arrastar** move o botão, sem disparar ação.

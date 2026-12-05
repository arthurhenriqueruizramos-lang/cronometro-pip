# Cronômetro PiP

Cronômetro simples para Android 8.0 ou mais novo, com modo sobreposto (Picture-in-Picture).

## Funções
- **Toque no número** (ou no botão verde) para iniciar ou pausar.
- **Zerar** (à esquerda) e **Volta** (à direita), com tempo parcial e total.
- **Modo sobreposto**: botão no canto superior direito. Se você sair do app com o cronômetro rodando, ele também entra sozinho em modo sobreposto.
  Na janelinha flutuante, toque nela para ver os botões **Pausar/Iniciar** e **Zerar**.
- A tela fica ligada enquanto o cronômetro está rodando.
- O tempo continua certo mesmo se o app for fechado (ele é calculado pelo relógio do aparelho, não por contagem).

## Como gerar o APK

### Opção A: GitHub (não precisa instalar nada)
1. Crie um repositório no GitHub e envie esta pasta inteira (incluindo a pasta oculta `.github`).
2. Abra a aba **Actions**. O processo **Gerar APK** roda sozinho (cerca de 3 a 5 minutos).
3. Quando terminar, abra a execução e baixe **Cronometro-APK** em *Artifacts*. Dentro do .zip está o `app-release.apk`.

### Opção B: Android Studio
1. No Android Studio, use **File > Open** e escolha esta pasta. Aceite se ele oferecer configurar o Gradle.
2. Use **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
3. O APK fica em `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar no celular
Copie o APK para o celular, abra o arquivo e permita "instalar apps de fontes desconhecidas" quando o Android pedir.
O APK é assinado com uma chave de teste, o que serve para uso pessoal, mas não para publicar na Play Store.

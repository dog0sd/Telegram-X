{
  description = "Telegram X development environment";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";
    flake-utils.url = "github:numtide/flake-utils";
    rust-overlay = {
      url = "github:oxalica/rust-overlay";
      inputs.nixpkgs.follows = "nixpkgs";
    };
  };

  outputs = { nixpkgs, flake-utils, rust-overlay, ... }:
    flake-utils.lib.eachSystem [ "aarch64-darwin" "x86_64-darwin" "x86_64-linux" "aarch64-linux" ] (system:
      let
        pkgs = import nixpkgs {
          inherit system;
          overlays = [ rust-overlay.overlays.default ];
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };
        inherit (pkgs) lib;

        props = lib.listToAttrs (map
          (line:
            let kv = lib.splitString "=" line;
            in lib.nameValuePair (lib.head kv) (lib.concatStringsSep "=" (lib.tail kv)))
          (lib.filter (line: line != "" && !(lib.hasPrefix "#" line))
            (lib.splitString "\n" (builtins.readFile ./version.properties))));

        abi = if pkgs.stdenv.hostPlatform.isAarch64 then "arm64-v8a" else "x86_64";
        emulatorApi = "36";

        android = pkgs.androidenv.composeAndroidPackages {
          cmdLineToolsVersion = "latest";
          platformToolsVersion = "latest";
          buildToolsVersions = [ props."version.build_tools" ];
          platformVersions = [ "${props."version.sdk_compile"}.0" emulatorApi ];
          cmakeVersions = [ props."version.cmake" ];
          includeNDK = true;
          ndkVersions = [ props."version.ndk_legacy" ] ++ lib.optional (!pkgs.stdenv.hostPlatform.isDarwin) props."version.ndk_primary";
          includeEmulator = true;
          includeSystemImages = true;
          systemImageTypes = [ "google_apis" ];
          abiVersions = [ abi ];
          includeSources = false;
        };
        ndkPrimaryDarwin = pkgs.stdenvNoCC.mkDerivation {
          name = "android-ndk-r30-darwin";
          src = pkgs.fetchurl {
            url = "https://dl.google.com/android/repository/android-ndk-r30-darwin.zip";
            hash = "sha256-0SVjTel7Jt6x4bsaVi+dg5qlgD0XhKHkFEhfXMvmc58=";
          };
          nativeBuildInputs = [ pkgs.unzip ];
          dontFixup = true;
          unpackPhase = "unzip -q $src";
          installPhase = "mv android-ndk-r30 $out";
        };
        sdk =
          if pkgs.stdenv.hostPlatform.isDarwin then
            pkgs.runCommand "android-sdk-with-ndk-primary" { } ''
              mkdir -p $out/libexec
              cp -as ${android.androidsdk}/libexec/android-sdk $out/libexec/android-sdk
              chmod u+w $out/libexec/android-sdk $out/libexec/android-sdk/ndk
              ln -s ${ndkPrimaryDarwin} $out/libexec/android-sdk/ndk/${props."version.ndk_primary"}
            ''
          else android.androidsdk;
        sdkRoot = "${sdk}/libexec/android-sdk";
        jdk = pkgs.jdk25;
        rustToolchain = pkgs.rust-bin.stable.${props."version.rust"}.minimal.override {
          extensions = [ "rust-src" ];
          targets = [
            "aarch64-linux-android"
            "armv7-linux-androideabi"
            "i686-linux-android"
            "x86_64-linux-android"
          ];
        };
      in
      {
        devShells.default = pkgs.mkShell ({
          packages = with pkgs; [
            sdk
            jdk
            rustToolchain
            kotlin-language-server

            gnumake
            perl
            python3
            nasm
            yasm
            gperf
            pkg-config
            ninja

            git
            git-lfs
            wget
            unzip
            gnused
            coreutils
            bash

            scrcpy
            android-tools

            bun
            nodejs
            cloudflared
            mkcert
            caddy
            httpie
            websocat

            ffmpeg
            imagemagick
            exiftool

            ripgrep
            fd
            jq
            gh
          ];

          ANDROID_HOME = sdkRoot;
          ANDROID_SDK_ROOT = sdkRoot;
          ANDROID_NDK_ROOT = "${sdkRoot}/ndk/${props."version.ndk_primary"}";
          JAVA_HOME = jdk.home;
        } // lib.optionalAttrs pkgs.stdenv.hostPlatform.isLinux {
          GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdkRoot}/build-tools/${props."version.build_tools"}/aapt2";
        } // {

          shellHook = ''
            export PATH="${sdkRoot}/emulator:${sdkRoot}/platform-tools:$PATH"
            export ANDROID_AVD_HOME="$PWD/.android/avd"
            export ANDROID_USER_HOME="$PWD/.android"

            if [ ! -f local.properties ]; then
              sed "s|^sdk.dir=.*|sdk.dir=${sdkRoot}|" local.properties.sample > local.properties
              echo "local.properties created from sample: fill telegram.api_id / telegram.api_hash"
            elif ! grep -qx "sdk.dir=${sdkRoot}" local.properties; then
              sed -i "s|^sdk.dir=.*|sdk.dir=${sdkRoot}|" local.properties
              grep -q '^sdk.dir=' local.properties || echo "sdk.dir=${sdkRoot}" >> local.properties
            fi

            RUST_HOME="''${XDG_CACHE_HOME:-$HOME/.cache}/tgx-rust"
            RUST_HOST=$(rustc -vV | awk '/^host:/ {print $2}')
            mkdir -p "$RUST_HOME/toolchains"
            ln -sfn "$(rustc --print sysroot)" "$RUST_HOME/toolchains/${props."version.rust"}-$RUST_HOST"
            if grep -q '^rust.dir=' local.properties; then
              sed -i "s|^rust.dir=.*|rust.dir=$RUST_HOME|" local.properties
            else
              echo "rust.dir=$RUST_HOME" >> local.properties
            fi

            if [ ! -d "$ANDROID_AVD_HOME/tgx.avd" ]; then
              mkdir -p "$ANDROID_AVD_HOME"
              echo no | avdmanager create avd -n tgx -k "system-images;android-${emulatorApi};google_apis;${abi}" -d pixel_7 >/dev/null 2>&1 \
                && echo "AVD 'tgx' created: emulator -avd tgx"
            fi
          '';
        });
      });
}

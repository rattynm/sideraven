{
  description = "Development shell for Sideraven";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";

  outputs =
    { nixpkgs, ... }:
    let
      # Google only ships the Linux SDK and NDK for x86_64.
      system = "x86_64-linux";

      pkgs = import nixpkgs {
        inherit system;
        config = {
          allowUnfree = true;
          android_sdk.accept_license = true;
        };
      };

      # Keep in step with gradle/mozconfig.gradle (ANDROID_BUILD_TOOLS_VERSION).
      buildToolsVersion = "37.0.0";

      android = pkgs.androidenv.composeAndroidPackages {
        # compileSdk{Major,Minor}Version in android-components/.config.yml
        platformVersions = [ "37.2" ];
        buildToolsVersions = [ buildToolsVersion ];
        # automation/iceraven/install-sdk.sh
        includeNDK = true;
        ndkVersions = [ "29.0.14206865" ];
        includeCmake = false;
      };

      sdkRoot = "${android.androidsdk}/libexec/android-sdk";
      buildTools = "${sdkRoot}/build-tools/${buildToolsVersion}";
    in
    {
      devShells.${system}.default = pkgs.mkShellNoCC {
        packages = [
          android.androidsdk
          pkgs.jdk17
          # pyyaml: used by generate_crash_reporter_sources.py in prepare.sh
          (pkgs.python3.withPackages (ps: [ ps.pyyaml ]))
          pkgs.git
          pkgs.unzip
          pkgs.wget
        ];

        JAVA_HOME = pkgs.jdk17.home;

        # ANDROID_SDK_ROOT is left unset on purpose: prepare.sh would write it to local.properties,
        # which wins over ANDROID_HOME and would go stale whenever flake.lock is updated.
        ANDROID_HOME = sdkRoot;

        # The aapt2 that Gradle downloads from Maven is not patched for NixOS; use the SDK's.
        GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${buildTools}/aapt2";

        shellHook = ''
          unset ANDROID_SDK_ROOT
          # apksigner, zipalign, aapt2
          export PATH="$PATH:${buildTools}"
        '';
      };
    };
}

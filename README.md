# MasterJi Desktop

An unofficial MasterJi client for Windows x64. Java is bundled. You need the [WebView2 Runtime](https://developer.microsoft.com/en-us/microsoft-edge/webview2/#download-section). macOS and Linux are currently unsupported.

## Install with PowerShell

Once [Releases](https://github.com/palSayan1000/UnOfficial-MasterJi-Desktop-App/releases) includes `MasterJi-Setup.exe`, run this in PowerShell. Complete the installer when prompted. It creates a desktop shortcut, then the last command launches MasterJi.

```powershell
& {
    $ErrorActionPreference = 'Stop'
    $setup = Join-Path $env:TEMP 'MasterJi-Setup.exe'
    $url = 'https://github.com/palSayan1000/UnOfficial-MasterJi-Desktop-App/releases/latest/download/MasterJi-Setup.exe'
    Invoke-WebRequest -Uri $url -OutFile $setup -UseBasicParsing
    $install = Start-Process -FilePath $setup -Wait -PassThru
    if ($install.ExitCode -ne 0) { throw 'Installation did not finish.' }
    Start-Process -FilePath (Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'MasterJi.lnk')
}
```

MasterJi checks for updates every five days. Press **Alt+Space → Check for updates** to check sooner.

If you use MasterJi Desktop, please [star the repository](https://github.com/palSayan1000/UnOfficial-MasterJi-Desktop-App).

[Build from source or contribute](CONTRIBUTING.md)

<details>
<summary>Unofficial client and licensing</summary>

> [!IMPORTANT]
> **Disclaimer — Unofficial Desktop Client**
>
> **This is an independently developed, unofficial, open-source desktop client for MasterJi.**
>
> This project is **NOT affiliated with, endorsed by, sponsored by, or officially maintained by MasterJi or ChaiCode**.
>
> All trademarks, brand names, logos, copyrighted content, and third-party assets associated with MasterJi and ChaiCode remain the property of their respective owners.
>
> The use of the MasterJi name is solely for identification and descriptive purposes. No ownership of the original platform, its services, branding, or proprietary content is claimed.
>
> This project is intended to provide an alternative desktop experience for existing MasterJi users. It does not grant access to any restricted or paid content without appropriate authorization.
>
> **The MIT License applies exclusively to the original source code and contributions of this project. It does not extend to any third-party intellectual property, proprietary content, trademarks, or branding.**
>
> If you are a rights holder and have any concerns regarding this project, please contact the maintainer(me) through a GitHub issue or in masterji for prompt review and resolution.

</details>

# 第三方元件聲明（Third-party notices）

本 App（日文字幕）打包了下列第三方元件。各元件的著作權屬於原作者。

## Apache License 2.0

授權全文見 [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt)。

| 元件 | 版本 | 用途 |
|---|---|---|
| [Kuromoji](https://github.com/atilika/kuromoji)（core、ipadic），Atilika Inc. | 0.9.0 | 分詞和漢字讀音 |
| [OpenCC](https://github.com/BYVoid/OpenCC) 字典（檔案未修改） | 1.4.2 | 簡體轉台灣字形 |
| Kotlin 標準函式庫、JetBrains annotations，JetBrains | 2.4.21／23.0.0 | 程式語言 |
| kotlinx.coroutines，JetBrains | 1.11.0 | 非同步處理 |
| AndroidX 函式庫，The Android Open Source Project | 多個 | ML Kit 的相依元件 |
| OkHttp、Okio，Square | 3.0.0／1.6.0 | ML Kit 的相依元件 |
| Guava ListenableFuture、javax.inject | 1.0／1 | ML Kit 的相依元件 |
| Firebase components／encoders、Android DataTransport，Google | 多個 | ML Kit 的相依元件 |

## Google 的 SDK

| 元件 | 版本 | 條款 |
|---|---|---|
| ML Kit Translation | 17.0.3 | [ML Kit Terms](https://developers.google.com/ml-kit/terms) |
| Google Play services（base、basement、tasks） | 18.x | [Android Software Development Kit License](https://developer.android.com/studio/terms) |

這些 SDK 內含的開源元件授權見 [licenses/google-sdk-third-party.txt](licenses/google-sdk-third-party.txt)。
備援翻譯使用的語言模型由 ML Kit 在執行時下載，不包含在安裝檔裡。
語音辨識和系統翻譯使用 Android 系統提供的服務，也不包含在安裝檔裡。

## Kuromoji 和 mecab-ipadic 的 NOTICE（原文）

~~~text
# Kuromoji Japanese Morphological Analyzer

Copyright 2010-2015 Atilika Inc. and contributors (see `CONTRIBUTORS.md`)

This software also includes a binary and/or source version of data from
`mecab-ipadic-2.7.0-20070801`, which can be obtained from 

- http://atilika.com/releases/mecab-ipadic/mecab-ipadic-2.7.0-20070801.tar.gz
- http://jaist.dl.sourceforge.net/project/mecab/mecab-ipadic/2.7.0-20070801/mecab-ipadic-2.7.0-20070801.tar.gz

## mecab-ipadic-2.7.0-20070801 Notice

    Nara Institute of Science and Technology (NAIST),
    the copyright holders, disclaims all warranties with regard to this
    software, including all implied warranties of merchantability and
    fitness, in no event shall NAIST be liable for
    any special, indirect or consequential damages or any damages
    whatsoever resulting from loss of use, data or profits, whether in an
    action of contract, negligence or other tortuous action, arising out
    of or in connection with the use or performance of this software.

    A large portion of the dictionary entries
    originate from ICOT Free Software.  The following conditions for ICOT
    Free Software applies to the current dictionary as well.

    Each User may also freely distribute the Program, whether in its
    original form or modified, to any third party or parties, PROVIDED
    that the provisions of Section 3 ("NO WARRANTY") will ALWAYS appear
    on, or be attached to, the Program, which is distributed substantially
    in the same form as set out herein and that such intended
    distribution, if actually made, will neither violate or otherwise
    contravene any of the laws and regulations of the countries having
    jurisdiction over the User or the intended distribution itself.

    NO WARRANTY

    The program was produced on an experimental basis in the course of the
    research and development conducted during the project and is provided
    to users as so produced on an experimental basis.  Accordingly, the
    program is provided without any warranty whatsoever, whether express,
    implied, statutory or otherwise.  The term "warranty" used herein
    includes, but is not limited to, any warranty of the quality,
    performance, merchantability and fitness for a particular purpose of
    the program and the nonexistence of any infringement or violation of
    any right of any third party.

    Each user of the program will agree and understand, and be deemed to
    have agreed and understood, that there is no warranty whatsoever for
    the program and, accordingly, the entire risk arising from or
    otherwise connected with the program is assumed by the user.

    Therefore, neither ICOT, the copyright holder, or any other
    organization that participated in or was otherwise related to the
    development of the program and their respective officials, directors,
    officers and other employees shall be held liable for any and all
    damages, including, without limitation, general, special, incidental
    and consequential damages, arising out of or otherwise in connection
    with the use or inability to use the program or any product, material
    or result produced or otherwise obtained by using the program,
    regardless of whether they have been advised of, or otherwise had
    knowledge of, the possibility of such damages at any time during the
    project or thereafter.  Each user will be deemed to have agreed to the
    foregoing by his or her commencement of use of the program.  The term
    "use" as used herein includes, but is not limited to, the use,
    modification, copying and distribution of the program and the
    production of secondary products from the program.

    In the case where the program, whether in its original form or
    modified, was distributed or delivered to or received by a user from
    any person, organization or entity other than ICOT, unless it makes or
    grants independently of ICOT any specific warranty to the user in
    writing, such person, organization or entity, will also be exempted
    from and not be held liable to the user for any such damages as noted
    above as far as the program is concerned.
~~~

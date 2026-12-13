package com.quadrant.core.crypto

import com.quadrant.core.data.BackupCrypto
import com.quadrant.core.data.Note
import com.quadrant.core.data.NoteLock
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Runs on every platform: the JVM (Android, desktop) and Apple (macosX64 here, the same appleMain
 * code the iPhone runs). Every vector below was made by the old JCA code on the JVM (2026-11-15),
 * so passing on Apple means an iPhone opens what Android and the desktop sealed, byte for byte.
 */
class CrossPlatformCryptoTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun seq(n: Int, start: Int = 0) = ByteArray(n) { (start + it * 7).toByte() }
    private val b64 = Base64.Default

    @Test fun sha256() {
        assertContentEquals(hex("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"), Crypto.sha256("abc".encodeToByteArray()))
        assertContentEquals(hex("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"), Crypto.sha256(ByteArray(0)))
    }

    @Test fun pbkdf2() {
        assertContentEquals(hex("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783"), Crypto.pbkdf2Sha256("passwd".toCharArray(), "salt".encodeToByteArray(), 1, 512))
        assertContentEquals(hex("974435b6de4cd45d64e58ef9a5a0942abfa74b5386a6a0aba243a46bcf632e79"), Crypto.pbkdf2Sha256("pässwörd ✓ 🎉".toCharArray(), seq(16, 3), 1000, 256))
        assertContentEquals(hex("e6dc6fddb5401c3d1f3564cfb8af23f1460cb9af442876dd3c57a26ca2010d67"), Crypto.pbkdf2Sha256("".toCharArray(), seq(16, 9), 1000, 256))
    }

    private val gcm = mapOf(
        0 to "46ca9cab052a78af99199e0e80ca0ef9",
        1 to "b565aa7ceb0459455dd7686d764c4a06fb",
        15 to "b58544b8e7ddac1327b2c19073388ab532cb873ef32e214793692937605681",
        16 to "b58544b8e7ddac1327b2c19073388a741d1597376301c8348f24bed402b56362",
        17 to "b58544b8e7ddac1327b2c19073388a74affbcd60067bb9a01967fce6d92cc51402",
        100 to "b58544b8e7ddac1327b2c19073388a74af1cd8cc5c7794a67cebf3ec61f88c4a73033abe14d24c67c56dc0343561bc26c5fd" +
            "34324f2137044f5a86d3438139977b0d04cd4c4444a5028abf88f69a30d4993751df1130535a9d8d5a14df052672d2ce0de0" +
            "372b31141a7488819f175eb86a780df7",
        5000 to "b58544b8e7ddac1327b2c19073388a74af1cd8cc5c7794a67cebf3ec61f88c4a73033abe14d24c67c56dc0343561bc26c5fd" +
            "34324f2137044f5a86d3438139977b0d04cd4c4444a5028abf88f69a30d4993751df1130535a9d8d5a14df052672d2ce0de0" +
            "27cf65b17a8fb0cac3a0dc482801c047ce37d183c0f5bbf557ec8a0813e98c53c2d8b6ab752afeecb62eb111f7daa7fafe89" +
            "805e19634eb86bf7f8df356cf148e1dad29969dcb3a5902abaf7abad2aa19751c090d9159587b04f3947d885b5371921f9a8" +
            "45dff444fce8a55fb230195dbc12204ef805f669b804a1a5b8077d0c73d350aad57793d050b49e484b9cc2d20c72a2cd4cd7" +
            "024e8801518e08948bd79e4b9fdbe00501336c2170890daa896047ed3a924868854dcbcfba1751e8da752069a07e52e4290e" +
            "4f73880e402197d85e465c1c2047178b4713d2ca95e4c2acc36d646b6c8aafb7a9ce8445028c9299798926cbf5b5c8d11125" +
            "e78f614c3c6cbf91213a321be3efa5c62d19dc4e756ab1a3e34ffbe29512ae7511818995a43ad833526e9d3f5da0186f1d0e" +
            "d42470a600953552711b4b49bc1c7799ff8a95b286508d161481af4205c466e0c5e2f40e4a33f8095e3854d652249c1e2ad3" +
            "6bd514de1085e350d8da8ebcd21f3b1e38d3f67d8bb993abcf21f3e705cc2b8d19feaab4dbb56e3046c5a0b97dd83e0d5109" +
            "a3429c855d452e8c5be2c862aafac883b28b90611fff773e4bc58599a4f0ab896a976c1b7f896b5eeec8c4af3f5276b0c556" +
            "a1fec0b6bbefa087f403a057a3185fe347df3e1e072380cf39434f90697d5cf6f83a1065fe34212a20a5a571369120293b1b" +
            "25bb13c88dd7e58591a31b104c19cdad9a14231e98f727bc1e28012dd798b14d23f852d4bc848bf3ffa96bf8cdd13ac7eb1b" +
            "f916e8354b41c479ac08eb648a1e5be50c278c2889a50e9c13d62d24b4816fb4e470846d6516b94fba54d574ff5df9e05df3" +
            "86d5406d2fa1a4b956e399322bc9eb7e7ff67035d1b0a913bb7d3aeef246b158fbf516856fd0a2d471e8eafa79a6f7b356d5" +
            "dac472037f26eea9e99cbbb9c86d979249dab7c31b8fa77752e05b3dea0efbbe6799b63f2bd0c095e6c6c719ad66328d2ad5" +
            "5e0743349362af328d26c3426fa4b7f2cdcefd677a00cb23b9844f25f6c97b4fa952b17d67aeaf45c4aac5fc8fbe43518d3d" +
            "b14a0873b8948e4f2c33eff6565fc91ebfb2e537185f7349bc36105e2d201b48cfc129a2313b33e48c92c4472b4f89308568" +
            "bfd6afcb97960b53ecfdaa1932c67650013c81a962458c7c0929e8af36246c4b706d2aa6a5fa5acfc9046a9e14d1c7b745ab" +
            "e704b029aef0a7cd1d687823f1cab1d0e2405d053768a0023a0a662108fb40f595f61ff1a9b21681c921eb32acbf20585da9" +
            "21fe5932dbd9e61950635893f5d6d77ae04aa178011f23a58931d2000d74788f14a1a49ff39b4487f19489215efa4f2daaf4" +
            "fcf358761028db39b419f11f5c8cf5d1c93ea52ec6ca8fa6de6416c23811068877814da1c879d4104f365afb0f7e34fb7fb8" +
            "509ebef0c2cfecf0ecb95c8d415d7a06e3132ff769118147d00373359d99c69a34389da81860afaae28aae15e6da726e9f9e" +
            "b5e53c62feeea564c142befaffdeb391b72afb163350b588770e03552025d852eaf6abe0fb1a2de520209835a3444ab431a3" +
            "95c758c70f8e3b54685405881db069de42d49eaead868d103aa2cddf08eb21033c1ece670bc5b95dc3551729ecc2ae825c21" +
            "88e6172e3bb17776d039db1a4a7166b7f3a741f026a8c218cf002909a78647bd2300d7af8ded6cb8d33c5bd5df0ab1287f24" +
            "47f6926a7bfafc1d7defb13b4ebf8fc7cad7125607551f7c434e5ba4ec199c5e2878afbbeb13de0ff745f45c76bfcaee1b68" +
            "331741a55c2ae565e5beb245386a876e537bbe5908c152249f026ab541d1d536b1d86a4063d23df88024fb35a7ea0738cb70" +
            "83af9f0406258cb13e9a13401260da725f7081fbed0370a7e0a188b0f26acabbb559bfdb47dcd752c45c1f089f736d663f26" +
            "30a45d9a5f858f8992089394cf005929c3564c32bd5796231d9f9886707b010944e920a5163e420b428c8039815432d7f2b4" +
            "32674907c4b424be164482005af513869e7c2052acea6ef49a0a806b9f39786a09740379464f03d783d21ae3f3a7a339c4db" +
            "2f44b97eab031bafc32a9efc11122c2d8f7fe0cd0ca40d2f672fdde195f9e53dfbf680095ebac4f775b3563ea76c16ca971d" +
            "72d48c66f45ceee2d9a0698854f4bfd5559b3956897331b8fd4be0dcda282fa708dea64c1ce912c529343d193644d99ee93b" +
            "a7dcad2f0154067c5630f3d58857d997ebe41f7cf8d08badee878d964b71669fdf147bb3a082caa426ef348da846195ab53d" +
            "2888912881219a311aed46437f42aa950237900fc6c732b4a62618cc7a6e8df8436ed2b381e207de5b79b4137155129c9f47" +
            "ecfd0b94d889e5e3dc11da9fc5f2476b73ed845c2dcdeb839e56bc839042e7ff59924a202cf4200fc97ea361d4c93e86b927" +
            "0022d4048ce43aa47f4b157c4e4156b0820018e6376516a8918cb51f2bbe6efca16741af281b4c478e4015e0a969c7755c5d" +
            "4b8fb27cfae9b68535cbb32a43ce59c062c5fd10c0c8c7825f991c52430c0b707306f7aedd2ba2a71fb9466d49acb6d7ef87" +
            "0e80cd1cfa84afe6df8cd540f0021b3995a916c6aec53dca9433658bcae0372c017072c0232e036373fedb8b8f3a744c8b72" +
            "bb0d16180646f15eefe6b272a200148f8ba620d151e633ac7bd6189e52dcca37de8fb2dfe37df82fa357598c855641433193" +
            "f2412b02ea876d3f4b136cfefd74c7aee3815702c069bae15292963d9710e1adae00a46b61240390c551ecaa1db3bc9c4dff" +
            "976dedd57bcf5eb17217c61d5eda75fdef6bd85c381d007c5f90321cfae2469a32eafc95c5c6bced50424e6f7d35b16dd4c1" +
            "f6f768fa639a78daaeffd66f5de595e553203e6b4d84dfa473482b860fee75705a780fcf6eac2477ca973f9bcd526ce93ffa" +
            "e33240f085681505cf616865c0d867a9474ebad811b71e0fdbd188a1fb0664d28b4c8cba9d74c6bff996032e32f43c2dee5a" +
            "3ddd08502f5cf710005f8040ff12648317abc0eb8b4311115721b6f2171dcbfe463234af821e3155efdf8cd8430f3c6904c7" +
            "8ffa09e0126e1b2edc2dba930d5b8e7459221aee12945d411ab96dc19d5cecbf496132cbdd62598776265c3f4151fec7514e" +
            "3ca91a49b63281383dd1b03c26ad9e0493c5cf94a78d19af52135a7c6a08ed2fdcefc2bcb0c74bdd95c85788884666818d0d" +
            "34f67513bd3b2ddb3c297ffe7ca2580a54d64a261ce1bd08435a3cbf27ba08c870b4b039a8022e9ead3fee45dd2698cd61ab" +
            "9ded299931dbd337fdcbb2f53948672e93ec9fa9162b74463b9a633908785ef991f0aef3fa47d2447d63f616bf86dc1e6e4d" +
            "9adc2b3be2311ecf352829b21f09a81e22736f2b838813788527a8b0181521a187dab3dc49722cc317ce7664432cba354dfa" +
            "aac6da5a6a6de2d96b5db6cac52d91d7f603368dc9b7212597d7b882a9f3b09cc931bc1fdeb02cdfde656bc1a236badcab9c" +
            "9112886e476660a03435ddab481e1a6a12c589f47a9a96acefbaa733512b0de9989329c54c09c5422c6db3f5cfa455172630" +
            "4dcb32112a15ffd96b1fa5e934f8766104a83dcde9a6ed997ddf3c92c0e837834fe2d173cb4323e5b26161e591865ecc5e29" +
            "7493af70bc869d73b78758deb0c015fd0c5bf8353f5c04a7496d6fa689cf3b06c980feeb1f92a1070f92c197a576fb0a258c" +
            "083b3bd7d448826c9f87b27590ce0a869d29be3372610c551dcf92375eb3aeaf8b682ab04e1bf92a1c71f4985b01a3fe745c" +
            "6077a4547c32239959b4c02140c095a3584a77811433b547f1d85c0f735e3aded003ab5524b5bafb162732434ccc3899d3b4" +
            "435d4c8861521b2d558152ac365b7c5e5c79d5966b27515c08258e66982dd28d2e88e92fda185e49b2f7cf0ce9229b4edec9" +
            "822690e3335c6d7fb5a0b2419280c9fb190320e95f2bfb8d9a3e40567a67d755fccd41575caec739957eda7b7c69b9e7af78" +
            "540fe0f0a2e63e0a286def73c206c870b7b6e50d54ee193e6e8137571bcbbc742307484423615501a6e9c666d42cc837f0bf" +
            "db0b359f31904391833291e89e24b8f6380fbf8f3d96fb661fc44fc9b71ce53c3e8e68da861b8f62eab30c424622733de4bc" +
            "ef753a14f5269d5512da414a1632c4668dc9968b575997402550ae61aadd6927b771d7769f4d1764b90373ec12270b974639" +
            "467b43749cbeaea9d906358a0c356fc04ba0195f2c611daaa5665da8ceb228557e75051cf260b020102f214628646ede727e" +
            "48911c6d3b4cbb62b3bcf4803da77d00ef32f9c829ba351710c479a04fc286bee8f19547fe973553a0dc8ccac4d628815b08" +
            "56e4e93f44e30b9ea2ec9217979b657205aa6e703ce1f3e702793d29494ce5623b9bf211b7d22f0b19e2616e851b0c38a415" +
            "b617ffd9053a6e9caaa9c43bd593ac22e86aad1e113b9739614fd54d0efe39c26bf5cdb9f40b9919cc534a93e9522ac1c9b0" +
            "16baa31ad721aca6ff08a796bf2525673fdc85829525ae4122e6013bc3d081aace254e1a2b8a345ea91419980a4f17018e34" +
            "f63147b2a2b90953dfb1ac9d5074cc222dacea177156cef64b93a315c562f60e1c1142d85a7ef9797bc95e83284747afbd29" +
            "908feb9802ba512751844f38e58b7825ca1dcdf73b8ed478a8fc65bc6fb57cbacc75c47f6366d57b1abcfb311c9f828d1ca3" +
            "d886182134ec2b7f017baccf703740a3172cbafa7834ca12d97d239296ccd5bb637dcccd5e65cc9f5d1aa16bb8bffb8886db" +
            "8f03773eec3f50640ad2ffb0bea1e1358c8796350d612dd28343cea9ed068f5b78872f1413e11a8799357447ebb154f6a79a" +
            "5e15a507d7710bb90462a73a7a90e7a9a1b4b0e83fa0e32bb795222e1a1f4714598fa1e234396895caa70be8959114ca250f" +
            "3aecfe184b74468866a331e14e08ac4eb5b1b322f2806f591edd1cf1e0596f530c8516960e0d0b7de3c86ad596c0ed65906a" +
            "2d6ecdb2b9e298792bbc6941071380a254cae80f89f6aca5fc3af1370f1a431c402f5354388ba637756bc75f7136da2b4774" +
            "1603fea4d65f84fee1f8393cb67392668f908a057ea0f0bfc328b6455794b1e8cfc7867364a5f97dc518fba11c93f14b6ec2" +
            "4c77a2fe1bcc710119cda5084d63b51cc9d81d5c2289bbde72c9e366db67231521121f6865edc2ac8f29d614f38349707970" +
            "bded744d975104593ef65ee27bd4b9051d8369502c6e079e1793fffda8479b59f73fcd0b550c2c7b7b27a26a805d3e0b848d" +
            "2c3597328b9c96e1eef3e12d71a32e847310438ef558c8ee9dd0ebe66ff6f22612a7575395d99d08461dc48f9cc77571837d" +
            "3370fb0cac1a4031d413d396f1774e03df6e0c654aea2b4612bac683ee507972a15c3c0680fc5453119f425b61ef5c04313e" +
            "6e5b42ddd3be6445c60bc1626bb44ff7c9bb5ed905bbaa600f9b9611a93da4e582ee265eb95646372bbd4afac947b074d53d" +
            "d33626034bad4d0fdb57268a609de30e66d69478cd022e9afba6dfc2cbebabeabd5b26b0b3e7b4dc41092ab0e6b2b69b2b50" +
            "21ff0191b1bdc867a0a109bacdb35d5b482aa6dd7b498f71affc56ffbf2ed7ad892ac5d78dc580a71675fd44f2875a0d50b6" +
            "8db700f111198dd8bc5d132192ff8f3b60e118f156822028c4ecf54ff5dcbd718085caee31325af2bbc1e6fcb2236d981e71" +
            "4f7df9125c7daaae81a15b74708be325794b3dd351f18d81d213833c2fdb5f5289075d509541e89acfaf6aef27aad94d414d" +
            "d03f45519e306069454c7e01708b18f670fb2ef8b2bdd0cb378fb8a910e3148d1f6b47ce9db90fb5b649a6cc2287d453192c" +
            "59636602b028a0c7821681fd47305011d9e55eb6b87cfd7716d5960c9dc301f8319675287f2a2d27417a34a5f901d04f26ee" +
            "ee2516d70e413e20a6bb2c29b76602ae3751f6eb0aff2293bddd73ef9b457103b85de33310ed1cdb655be1a4f36c8a1b492e" +
            "513ca7e17e353cf721b4f72c6a8485a98733836eec87026852cf0f5c6cd57d5adb2c54faec0cda31a02ae1205a0b8bd5ae0e" +
            "d42b22686932e7fc6023253331236a89b15e46def0d8c479a1bdd61d46a7ec6e1872f2c6010e4297c295d803d089d4f9a6dc" +
            "06977b0d24e8725302bf4a664e1b6e46830516abd613975b7b438b3e24cc90eb54961f604b6a9b401a8cece6f7d9cd26bed9" +
            "67d0766e5b14803ab855a3c9720216d07d3c476bcf609ef28ff3b19ab13bd38da240349f3e85ec938e04255e579452c0942e" +
            "9e45916c00ccf63e03016e6f9bbfba0c61fd8f8e318db35ff79a1e760ef0652a91d47a86c4fe6cc384613b4f70584c699717" +
            "55574130ce3fc660612d3784eb51077e7fb34fa35b17fb5af261f6d636f2fa27ba5d48387ee5f5c04100979a31f71aab0684" +
            "79dc4eabdacf7ce94a40cf0707d9e4a892394583c3a973b53ad79a7b5bb15432aca649b7d50e6168de9e533e641948d2ff08" +
            "3896e62db7fb524d03926fa2e5606e0ac4e871e4578ad00ac549d1b7bd06299d091437a0a13c6862bab46afb64eb82880941" +
            "c5f9d33a391bae7c9695e7e43fcae64760212541bc58b5087157a28a77bd1b5990ffb381529733d3f221a689fa2c2eae6d0d" +
            "b9a553e8082429c946e73e2a8f497450c6c06ce3b7cda85a9e5d4bbf3e079d2d5b329793139b2789985e460aa41b207c04fa" +
            "9fd5efcb7f3d2751090538aaca4420e13a85b6bf46b2a7961858198c311c3c34fed9436fac668ef00b16ff7648b6c67beff5" +
            "59cf72a9e315759dc07bd9827fb4343e10ae11be092cf5c3bd7b0bbf6865747f2673c5cbc7b0eaad1e846b10c412f1364664" +
            "bb612c30b864acf9a214b7bf656fc18882cb51bfe089c78104b14a558a481cc2cc3db4d518ff0fc3fc9b91e3771151e95c74" +
            "97df78c99e9db737c52a8b6b2d8d3af22d9241ca5cd91f4e2fae63840c47efcaf4fee8d202ef8a0df99395d2baf5e5a6498c" +
            "a66c56ec2f7b849d8fb631ca3e87b8b0",
    )

    @Test fun aesGcm() {
        val key = seq(32, 1); val iv = seq(12, 5)
        for ((n, want) in gcm) {
            val plain = seq(n, 11)
            assertContentEquals(hex(want), Crypto.aesGcmSeal(key, iv, plain), "seal $n")
            assertContentEquals(plain, Crypto.aesGcmOpen(key, iv, hex(want)), "open $n")
            val bad = hex(want).also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
            assertFailsWith<Exception> { Crypto.aesGcmOpen(key, iv, bad) }
        }
        assertContentEquals(hex("5a12ec457ce344651d028fda5435abb98bca1ec23ae2ba5ab076d5a74908ea331528658fa4f3c9689be30cb7dac1ee100032" +
            "475de7ddda6be82b53894b594e082d2853a5c77bb9ae6399e6c80c81b5f0c58cff2c0d1102c0143f8f323ccb1b3e6e7c4c48" +
            "d40b0fb079ac1bca19c1770652d1b1f0"), Crypto.aesGcmSeal(seq(16, 2), iv, seq(100, 11)), "AES-128")
    }

    @Test fun oldBackupOpens() {
        val env = """{"app":"quadrant","encrypted":true,"kdf":"pbkdf2-sha256","iterations":120000,""" +
            """"salt":"BAsSGSAnLjU8Q0pRWF9mbQ==","iv":"Bg0UGyIpMDc+RUxT",""" +
            """"data":"SjEI82P1121BFq1e35CvOgKQWysBe+0bC7fNSGUiCyQZmiD9vg4oXyKSOnhx0P3/3ojWteQxRniBrgmZHMRIqZLK/2ch77t85xo5ADc="}"""
        val pw = "correct horse ✓ battery".toCharArray()
        assertEquals("""{"tasks":[{"title":"Café ☕ naïve 日本語 🎉","n":1}]}""", BackupCrypto.decrypt(env, pw))
        assertNull(BackupCrypto.decrypt(env, "wrong".toCharArray()))
        val json = """{"a":"✓"}"""
        assertEquals(json, BackupCrypto.decrypt(BackupCrypto.encrypt(json, pw), pw))
    }

    @Test fun oldLockedNoteFileOpens() {
        val file = hex("514c4b31050c131a21282f363d444b52b38346bae9c3ae1121b4c3924d368876a91adace524996a47aedf1ee7ff68e487505" +
            "38bc1acc4e65c36bc2364b6fbe24c3fb363041df3506495c84d15d8f3b957d0b06cf425a46a7048cbd8ac89432d69f3153dd" +
            "1f0e51589b8b5816c10b2470d4c80fe229d167b37c89b2c83daede4a2e07c245c049d381c6f3b9f749e2880a15ef8e51ccc6" +
            "b4a9732cfcee8820b313f1dca5f8f0b7825c1f654cba75f9fadd336af34aefc4d09b6fdab1a7ee24b8f5adab28a399afc292" +
            "df139785ae413b45de83b735173ffbaa43d9f646c2e6a75db4361b5fb22c224cfe03f46ba60aa3a7be017f0e7dcd52a8d371" +
            "91d2aeba9c4a4d9ac0d0020ca0cf4ad1004c960f538c0e9289d590559dd9e6030331522f728b0bac8b6249d338904e6e874f" +
            "d5c1b81557eed8772e77a27c54e22b0c1488ceb3694da37a0a503fb2adba1021")
        assertTrue(NoteLock.isSealed(file))
        assertContentEquals(seq(300, 13), NoteLock.openBytes(seq(32, 1), file))
        val key = Crypto.randomBytes(32)
        assertContentEquals(seq(77), NoteLock.openBytes(key, NoteLock.sealBytes(key, seq(77))))
    }

    @Test fun oldLockedNoteOpensWithItsCode() {
        val sealed = b64.decode("eyJ2IjoxLCJraW5kIjoiY29kZSIsImhpZGVUaXRsZSI6dHJ1ZSwiaGludCI6InBpbiIsImRldmljZSI6IiIsIndoZXJlIjoiIiwi" +
            "c2FsdCI6InI0M0VrYTBKY2hMUURlTnBVSm01MHc9PSIsIndyYXBwZWQiOiJhaElHOXZ5SXhHbVloUTdzVVBoVXJoZmMxRjBsbjZm" +
            "SGU0Wnc2RlZkMW95VnBUVjUvQUVZTW5KTXlnUmt1QVB6cU9iVmhhcmYzYlB4eFZPZyIsImRhdGEiOiIrWFVPZFVWODJlOGkzenFi" +
            "aXp0OHUrTkdlaVBpQ05QNDBwT2lwb2JLZ0ozSHkwVnBpQTFENjk2MXZBZnBxRWNvSTVLbjcrZG1JS0JVbG9FeHpHc0t1VmEwS2l3" +
            "UGFsQjdjOWNPaUVlY2huZWRlaGlkRlVuK3FjNDd5RTZXRXY0PSJ9").decodeToString()
        val stored = Note(id = "n1", title = "", body = "", lock = "code", sealed = sealed)
        val opened = assertNotNull(NoteLock.openWithCode(stored, "1234"))
        assertEquals("The words ✓", opened.plain.body); assertEquals("Secret", opened.plain.title)
        assertNull(NoteLock.openWithCode(stored, "4321"))
    }

    @Test fun ecdsaFromJava() {
        val spki = b64.decode("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEPqtc4sf3j2pBsGgpetnqjxUMWOiElomBCCrHB8DL7DbSPwTx9DIFaGdxndC0KAAhTfnzabImYk/EsdOsm091fw==")
        val sig = b64.decode("MEYCIQC98u2ITzyARjcauNpmMK2jWP7IOYWyMItbiJO2IDncNwIhALsh43wjUK06jd0P1uFD45RAoBHnyvHpxNE2bzpk8rYE")
        val data = "QD1;scholar;1;2;id;Sam ✓".encodeToByteArray()
        assertTrue(Crypto.ecdsaP256Sha256Verify(spki, data, sig))
        assertFalse(Crypto.ecdsaP256Sha256Verify(spki, data + 1, sig))
        assertFalse(Crypto.ecdsaP256Sha256Verify(spki, data, sig.copyOf().also { it[10] = (it[10] + 1).toByte() }))
        assertFalse(Crypto.ecdsaP256Sha256Verify(spki.copyOf(40), data, sig))
    }

    @Test fun randomness() {
        val a = Crypto.randomBytes(32); val b = Crypto.randomBytes(32)
        assertEquals(32, a.size); assertFalse(a.contentEquals(b))
        val seen = IntArray(7)
        repeat(7000) { seen[Crypto.randomInt(7)]++ }
        assertTrue(seen.all { it in 800..1200 }, seen.joinToString())
    }
}

for v in 26.1.2 26.2 26.3; do
  fv=$(curl -sf https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml | grep -oE "<version>[^<]*\+$v</version>" | sed -E 's/<[^>]+>//g' | sort -V | tail -1)
  cp=$(gradle -q printClasspath -Pminecraft_version=$v -Pfabric_api_version=$fv | grep '^CP=' | cut -c4-)
  echo "@@@@ $v"
  javap -p -s -cp "$cp" net.minecraft.client.renderer.entity.player.AvatarRenderer | grep -A1 -E 'extractRenderState|shouldShowName|NameTag'
  javap -p -cp "$cp" net.minecraft.network.chat.Style | grep -E 'withFont|withColor'
  javap -p -cp "$cp" 'net.minecraft.network.chat.FontDescription' 'net.minecraft.network.chat.FontDescription$Resource'
done

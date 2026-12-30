package dev.mobileterminal;

import java.io.IOException;

/** Pinned debuerreotype rootfs used by Docker Official Images, not a Docker runtime.
 * Updating a URL alone cannot change the installed image. No remote scripts.
 */
public final class RootfsCatalog {
    private RootfsCatalog(){}
    public static final String VERSION="12 / bookworm-slim / 20261218";
    public static final class Image {
        public final String abi,architecture,filename,url,sha256,commit;
        private Image(String abi,String architecture,String commit,String sha256){
            this.abi=abi;this.architecture=architecture;this.sha256=sha256;this.commit=commit;
            filename="debian-bookworm-slim-20261218-"+architecture+".tar.gz";
            url="https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/"+commit+"/bookworm/slim/oci/blobs/rootfs.tar.gz";
        }
        public String directory(){return "debian-bookworm-slim-20261218-"+architecture;}
    }
    public static Image forAbi(String abi)throws IOException{
        if("arm64-v8a".equals(abi))return new Image(abi,"arm64","c6456e3451089a15330de6fa33c75d47fa1ef247","e8aec582d9747d2837a39db4c7b4a443b1e28562159b1ad600f6237f25b83900");
        if("x86_64".equals(abi))return new Image(abi,"amd64","487d9833dca11a746bb161bf9c7d7277a17c41b3","4f533ded413922a274cb1da49863b31e97ccade8007d1238b7644a7534bc3200");
        throw new IOException("Unsupported Linux ABI: "+abi);
    }
}

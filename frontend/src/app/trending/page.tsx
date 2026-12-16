import { notFound } from "next/navigation";
import { isTrendingEnabled } from "@/app/api";
import Container from "@/app/ui/container";
import TrendingResults from "@/app/ui/trending-results";

export default function TrendingPage() {
    if (!isTrendingEnabled()) {
        notFound();
    }

    return (
        <Container mode="container" className="padding-top-small padding-bottom-large">
            <TrendingResults />
        </Container>
    );
}
